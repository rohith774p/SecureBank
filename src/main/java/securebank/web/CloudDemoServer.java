package securebank.web;

import com.sun.net.httpserver.*;
import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * A deliberately temporary, bounded, visitor-isolated portfolio demonstration.
 * Public deployment has no JDBC connection and never persists visitor information to disk.
 * HTTPS is terminated by the hosting provider; never run this mode on an untrusted bare HTTP network.
 */
final class CloudDemoServer {
    private static final String WORKSPACE_COOKIE="__Host-SB_WORKSPACE";
    private static final String SESSION_COOKIE="__Host-SB_SESSION";
    private static final String COOKIE_ATTR="; Path=/; HttpOnly; Secure; SameSite=Strict";
    private static final SecureRandom RANDOM=new SecureRandom();
    private static final int MAX_WORKSPACES=48, CREATIONS_PER_MINUTE=12, REQUESTS_PER_MINUTE=100, AUTH_PER_MINUTE=15;
    private static final Duration IDLE=Duration.ofMinutes(30), MAX_AGE=Duration.ofMinutes(120);
    private final String origin,host;
    private final WebMain seed;
    private final Map<String,Workspace> workspaces=new HashMap<>();
    private final Window creationWindow=new Window();

    private static final class Window {
        private long start=System.nanoTime();
        private int count;
        boolean allow(int max) {
            long now=System.nanoTime();
            if(now-start>=TimeUnit.MINUTES.toNanos(1)) { start=now;count=0; }
            return ++count<=max;
        }
    }
    private static final class Workspace {
        final WebMain app;
        final Instant created=Instant.now();
        volatile Instant touched=created;
        volatile boolean closed=false;
        final Window requests=new Window(),auth=new Window();
        Workspace(WebMain app) { this.app=app; }
        boolean expired(Instant now) { return closed||now.isAfter(touched.plus(IDLE))||now.isAfter(created.plus(MAX_AGE)); }
    }
    private CloudDemoServer(String origin) {
        this.origin=origin;
        this.host=URI.create(origin).getRawAuthority().toLowerCase(Locale.ROOT);
        seed=WebMain.publicSeed(origin);
    }
    static void start() throws IOException {
        String configured=System.getenv("SB_PUBLIC_ORIGIN");
        if(configured==null||configured.isBlank()) configured=System.getenv("RENDER_EXTERNAL_URL");
        if(configured==null||configured.isBlank()) throw new IllegalArgumentException("Cloud mode requires HTTPS SB_PUBLIC_ORIGIN or RENDER_EXTERNAL_URL.");
        URI uri=URI.create(configured);
        if(!"https".equals(uri.getScheme())||uri.getHost()==null||uri.getRawUserInfo()!=null||
                uri.getRawQuery()!=null||uri.getRawFragment()!=null||
                !(uri.getRawPath().isEmpty()||uri.getRawPath().equals("/"))||uri.getPort()!=-1)
            throw new IllegalArgumentException("Set the canonical HTTPS origin (without path, port, query or fragment).");
        String origin="https://"+uri.getHost().toLowerCase(Locale.ROOT);
        int port=Integer.parseInt(System.getenv().getOrDefault("PORT","10000"));
        if(port<0||port>65535) throw new IllegalArgumentException("Invalid PORT.");
        // Public workspaces never consult SB_DB_URL or database secrets.
        CloudDemoServer cloud=new CloudDemoServer(origin);
        HttpServer server=HttpServer.create(new InetSocketAddress("0.0.0.0",port),32);
        server.createContext("/",cloud::handle);
        ThreadPoolExecutor executor=new ThreadPoolExecutor(4,6,30,TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(32),new ThreadPoolExecutor.CallerRunsPolicy());
        server.setExecutor(executor);
        ScheduledExecutorService reaper=Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t=new Thread(r,"demo-expiry");t.setDaemon(true);return t;
        });
        reaper.scheduleAtFixedRate(cloud::reap,1,1,TimeUnit.MINUTES);
        Runtime.getRuntime().addShutdownHook(new Thread(()->{server.stop(1);executor.shutdownNow();reaper.shutdownNow();}));
        server.start();
        System.out.println("SecureBank public demo: "+origin+" | listening on "+server.getAddress().getPort());
    }
    private synchronized void reap() {
        Instant now=Instant.now();
        workspaces.entrySet().removeIf(e -> {
            Workspace w=e.getValue();
            if(!w.expired(now)) return false;
            w.closed=true;return true;
        });
    }
    private synchronized Workspace lookup(String token) {
        Workspace w=workspaces.get(token);
        Instant now=Instant.now();
        if(w==null) return null;
        if(w.expired(now)) { w.closed=true;workspaces.remove(token);return null; }
        w.touched=now;return w;
    }
    private synchronized String create() {
        reap();
        if(workspaces.size()>=MAX_WORKSPACES||!creationWindow.allow(CREATIONS_PER_MINUTE)) return null;
        byte[] bytes=new byte[32];RANDOM.nextBytes(bytes);
        String token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        workspaces.put(token,new Workspace(seed.forkPublicDemo()));
        return token;
    }
    private synchronized void remove(String token,Workspace w) {
        w.closed=true;workspaces.remove(token,w);
    }
    private static String cookie(HttpExchange x,String name) {
        for(String header:x.getRequestHeaders().getOrDefault("Cookie",List.of())) {
            for(String item:header.split(";")) {
                String c=item.trim(),prefix=name+"=";
                if(c.startsWith(prefix)) {
                    String value=c.substring(prefix.length());
                    return value.matches("[A-Za-z0-9_-]{43}")?value:"";
                }
            }
        }
        return "";
    }
    private boolean originOk(HttpExchange x) {
        String given=x.getRequestHeaders().getFirst("Origin");
        String fetchSite=x.getRequestHeaders().getFirst("Sec-Fetch-Site");
        return (given==null||origin.equals(given))&&!"cross-site".equals(fetchSite);
    }
    private boolean postOk(HttpExchange x) {
        String type=x.getRequestHeaders().getFirst("Content-Type");
        return origin.equals(x.getRequestHeaders().getFirst("Origin"))&&originOk(x)&&
                "1".equals(x.getRequestHeaders().getFirst("X-SecureBank-Request"))&&type!=null&&
                type.toLowerCase(Locale.ROOT).startsWith("application/x-www-form-urlencoded");
    }
    private static void error(HttpExchange x,int code,String message) {
        WebMain.safeError(x,code,message);x.close();
    }
    private static void rateExceeded(HttpExchange x,String message) {
        x.getResponseHeaders().set("Retry-After","60");error(x,429,message);
    }
    private void handle(HttpExchange x) {
        try {
            WebMain.headers(x,true);
            String receivedHost=x.getRequestHeaders().getFirst("Host");
            if(receivedHost==null||!host.equals(receivedHost.toLowerCase(Locale.ROOT))) {
                error(x,403,"Use the configured public SecureBank URL.");return;
            }
            String path=x.getRequestURI().getPath(),method=x.getRequestMethod();
            if(path.equals("/healthz")) {
                if(!method.equals("GET")) { error(x,405,"Method not supported.");return; }
                WebMain.send(x,200,"text/plain; charset=utf-8","ok".getBytes(StandardCharsets.UTF_8));x.close();return;
            }
            if(!path.startsWith("/api/")) { seed.handle(x);return; }
            if(!method.equals("GET")&&!method.equals("POST")) { error(x,405,"Method not supported.");return; }
            if(!originOk(x)||method.equals("POST")&&!postOk(x)) { error(x,403,"Cross-origin or invalid application request rejected.");return; }
            boolean config=path.equals("/api/config")&&method.equals("GET");
            if(config&&!"1".equals(x.getRequestHeaders().getFirst("X-SecureBank-Request"))) {
                error(x,403,"Use the SecureBank application to initialize a demo workspace.");return;
            }
            String token=cookie(x,WORKSPACE_COOKIE);
            Workspace workspace=lookup(token);
            if(workspace==null&&config) {
                token=create();
                if(token==null) { rateExceeded(x,"The demo is busy. Please retry in one minute.");return; }
                workspace=lookup(token);
                x.getResponseHeaders().add("Set-Cookie",WORKSPACE_COOKIE+"="+token+COOKIE_ATTR);
                x.getResponseHeaders().add("Set-Cookie",SESSION_COOKIE+"="+COOKIE_ATTR+"; Max-Age=0");
            }
            if(workspace==null) { error(x,410,"Demo workspace expired. Reload the application for a fresh workspace.");return; }
            synchronized(workspace) {
                if(workspace.closed) { error(x,410,"Demo workspace expired. Reload the application.");return; }
                if(!workspace.requests.allow(REQUESTS_PER_MINUTE)) { rateExceeded(x,"Demo request limit reached. Please wait a minute.");return; }
                if((path.equals("/api/login")||path.equals("/api/register"))&&!workspace.auth.allow(AUTH_PER_MINUTE)) {
                    rateExceeded(x,"Demo authentication limit reached. Please wait a minute.");return;
                }
                if(path.equals("/api/reset-demo")) {
                    if(!method.equals("POST")) { error(x,405,"Method not supported.");return; }
                    if(x.getRequestBody().readNBytes(16385).length>16384) { error(x,413,"Request too large.");return; }
                    remove(token,workspace);
                    x.getResponseHeaders().add("Set-Cookie",WORKSPACE_COOKIE+"="+COOKIE_ATTR+"; Max-Age=0");
                    x.getResponseHeaders().add("Set-Cookie",SESSION_COOKIE+"="+COOKIE_ATTR+"; Max-Age=0");
                    WebMain.json(x,200,Map.of("ok",true));x.close();return;
                }
                workspace.app.handle(x);
            }
        } catch(Exception e) { System.err.println("Cloud demo request failed: "+e.getClass().getSimpleName());error(x,500,"Demo request failed. Try again later."); }
    }
}
