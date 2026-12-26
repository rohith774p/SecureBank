package securebank.web;

import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import securebank.exception.BankingException;
import securebank.io.*;
import securebank.model.*;
import securebank.service.*;
import securebank.service.AuthService.Session;
import securebank.storage.*;

/** HTTP adapter for the existing Java services; local modes or isolated cloud-demo workspaces. */
public final class WebMain {
    private static final String DEMO_PASSWORD = "SecureDemo#2026";
    private static final int SESSION_SECONDS = 30*60;
    private static final int MAX_SESSIONS = 500;
    private static final SecureRandom RANDOM = new SecureRandom();
    private final Store store;
    private final BankService bank;
    private final AuthService auth;
    private final Reports reports;
    private final boolean demo;
    private final String publicOrigin;
    private final String publicHost;
    private final Map<String,WebSession> sessions = new ConcurrentHashMap<>();
    private final Map<String,String> demoAccounts = new LinkedHashMap<>();
    private int port;
    private static final class WebSession {
        final Session principal;
        volatile Instant expires = Instant.now().plusSeconds(SESSION_SECONDS);
        WebSession(Session principal) { this.principal = principal; }
    }
    private static final class HttpError extends RuntimeException {
        final int code;
        HttpError(int code,String message) { super(message); this.code=code; }
    }
    private WebMain(Store store,Path data,boolean demo) {
        this(store,new AuthService(store),data,demo,null);
    }
    private WebMain(Store store,AuthService auth,Path data,boolean demo,String publicOrigin) {
        this.store=store; this.bank=new BankService(store); this.auth=auth;
        this.reports=data==null?null:new Reports(data.resolve("reports")); this.demo=demo;
        this.publicOrigin=publicOrigin;
        this.publicHost=publicOrigin==null?null:URI.create(publicOrigin).getRawAuthority().toLowerCase(Locale.ROOT);
    }
    static WebMain publicSeed(String origin) {
        Store store=new MemoryStore(AuditLogger.memoryOnly());
        WebMain app=new WebMain(store,new AuthService(store),null,true,origin);
        app.seed(); return app;
    }
    WebMain forkPublicDemo() {
        MemoryStore isolated=((MemoryStore)store).forkPublicDemo();
        WebMain app=new WebMain(isolated,auth.forkPublicDemo(isolated),null,true,publicOrigin);
        app.demoAccounts.putAll(demoAccounts);
        return app;
    }
    private boolean cloud() { return publicOrigin!=null; }
    private String sessionCookie() { return cloud()?"__Host-SB_SESSION":"SB_SESSION"; }
    private String cookieAttributes() { return "; Path=/; HttpOnly; SameSite=Strict"+(cloud()?"; Secure":""); }

    public static void main(String[] args) throws IOException {
        List<String> options=Arrays.asList(args);
        if(options.contains("--help")) {
            System.out.println("Usage: java -jar securebank-web.jar [--demo | --mysql] [--port=8080] OR --cloud"); return;
        }
        if(options.contains("--cloud")) {
            if(options.size()!=1) throw new IllegalArgumentException("Cloud mode cannot be combined with local or MySQL modes.");
            CloudDemoServer.start(); return;
        }
        if(options.stream().anyMatch(s -> !s.equals("--demo")&&!s.equals("--mysql")&&!s.matches("--port=[0-9]{1,5}"))
                || options.contains("--demo")&&options.contains("--mysql"))
            throw new IllegalArgumentException("Invalid options. Use --help.");
        int port=options.stream().filter(s->s.startsWith("--port=")).findFirst()
                .map(s->Integer.parseInt(s.substring(7))).orElse(8080);
        if(port<0||port>65535) throw new IllegalArgumentException("Invalid port.");
        boolean demo=!options.contains("--mysql");
        Path data=Path.of(System.getenv().getOrDefault("SB_DATA_DIR","data"),demo?"web-demo":"mysql");
        AuditLogger logger=new AuditLogger(data.resolve("audit.log"));
        Store store;
        if(demo) store=new MemoryStore(logger);
        else {
            DatabaseConnection db=DatabaseConnection.fromEnvironment(); db.check();
            store=new JdbcStore(db,logger);
        }
        WebMain app=new WebMain(store,data,demo);
        if(demo) app.seed();
        app.start(port);
    }

    private void seed() {
        auth.initAdmin("admin","Demo Administrator",DEMO_PASSWORD.toCharArray());
        var a=bank.register("arjun","Arjun Mehta",DEMO_PASSWORD.toCharArray(),AccountType.SAVINGS);
        var b=bank.register("meera","Meera Rao",DEMO_PASSWORD.toCharArray(),AccountType.CURRENT);
        demoAccounts.put("arjun",a.number()); demoAccounts.put("meera",b.number());
        Session arjun=auth.login("arjun",DEMO_PASSWORD.toCharArray(),Role.CUSTOMER);
        Session meera=auth.login("meera",DEMO_PASSWORD.toCharArray(),Role.CUSTOMER);
        bank.deposit(arjun,"25000.00"); bank.deposit(arjun,"15000.00");
        bank.withdraw(arjun,"2250.00"); bank.deposit(meera,"12000.00");
        bank.transfer(arjun,b.number(),"3500.00");
        bank.transfer(meera,a.number(),"1000.00"); bank.deposit(arjun,"8250.50");
        auth.logout(arjun); auth.logout(meera);
    }
    private void start(int requestedPort) throws IOException {
        HttpServer server=HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),requestedPort),32);
        port=server.getAddress().getPort();
        server.createContext("/",this::handle);
        server.setExecutor(new ThreadPoolExecutor(4,8,60,TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(32),new ThreadPoolExecutor.CallerRunsPolicy()));
        server.start();
        System.out.println("SecureBank Web | "+(demo?"DEMO (in-memory; simulated funds)":"MYSQL (persistent; simulated funds)"));
        System.out.println("Open http://127.0.0.1:"+port+" in your browser. Press Ctrl+C to stop.");
    }

    void handle(HttpExchange x) {
        try {
            headers(x,cloud());
            String host=x.getRequestHeaders().getFirst("Host");
            String normalized=host==null?"":host.toLowerCase(Locale.ROOT);
            if(cloud()?!publicHost.equals(normalized):!Set.of("127.0.0.1:"+port,"localhost:"+port).contains(normalized))
                throw new HttpError(403,"Use the configured SecureBank address.");
            String path=x.getRequestURI().getPath();
            if(path.startsWith("/api/")) {
                if(!x.getRequestMethod().equals("GET")&&!x.getRequestMethod().equals("POST"))
                    throw new HttpError(405,"Method not supported.");
                if(x.getRequestMethod().equals("POST")) validatePost(x);
                api(x,path);
            } else {
                if(!x.getRequestMethod().equals("GET")) throw new HttpError(405,"Method not supported.");
                String resource=switch(path) { case "/" -> "index.html"; case "/app.js" -> "app.js"; case "/style.css" -> "style.css"; default -> null; };
                if(resource==null) throw new HttpError(404,"Not found.");
                try(InputStream in=WebMain.class.getResourceAsStream("/web/"+resource)) {
                    if(in==null) throw new HttpError(404,"Not found.");
                    send(x,200,resource.endsWith(".js")?"text/javascript; charset=utf-8":resource.endsWith(".css")?"text/css; charset=utf-8":"text/html; charset=utf-8",in.readAllBytes());
                }
            }
        } catch (HttpError e) { safeError(x,e.code,e.getMessage()); }
        catch (DataAccessException e) { safeError(x,503,e.getMessage()); }
        catch (BankingException e) { safeError(x,400,e.getMessage()); }
        catch (IllegalArgumentException e) { safeError(x,400,"Invalid request field."); }
        catch (Exception e) { System.err.println("Web request failed: "+e.getClass().getSimpleName()); safeError(x,500,"Something went wrong. Check transaction history before retrying."); }
        finally { x.close(); }
    }
    static void headers(HttpExchange x, boolean cloud) {
        x.getResponseHeaders().set("X-Content-Type-Options","nosniff");
        x.getResponseHeaders().set("X-Frame-Options","DENY");
        x.getResponseHeaders().set("Referrer-Policy","no-referrer");
        x.getResponseHeaders().set("Cache-Control","no-store");
        x.getResponseHeaders().set("Content-Security-Policy",
                "default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self'; connect-src 'self'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'");
        if(cloud) x.getResponseHeaders().set("Strict-Transport-Security","max-age=31536000");
    }
    private void validatePost(HttpExchange x) {
        String origin=x.getRequestHeaders().getFirst("Origin");
        if(cloud()?!publicOrigin.equals(origin):origin!=null&&!Set.of("http://127.0.0.1:"+port,"http://localhost:"+port).contains(origin))
            throw new HttpError(403,"Cross-origin request rejected.");
        if(!"1".equals(x.getRequestHeaders().getFirst("X-SecureBank-Request")))
            throw new HttpError(403,"Missing application request header.");
        String type=x.getRequestHeaders().getFirst("Content-Type");
        if(type==null||!type.toLowerCase(Locale.ROOT).startsWith("application/x-www-form-urlencoded"))
            throw new HttpError(415,"Unsupported request format.");
    }
    private Map<String,String> fields(HttpExchange x) throws IOException {
        byte[] bytes=x.getRequestBody().readNBytes(16385);
        if(bytes.length>16384) throw new HttpError(413,"Request too large.");
        Map<String,String> fields=new HashMap<>();
        for(String entry:new String(bytes,StandardCharsets.UTF_8).split("&")) {
            if(entry.isEmpty()) continue;
            String[] parts=entry.split("=",2);
            String key=URLDecoder.decode(parts[0],StandardCharsets.UTF_8);
            String value=parts.length==2?URLDecoder.decode(parts[1],StandardCharsets.UTF_8):"";
            if(fields.putIfAbsent(key,value)!=null) throw new HttpError(400,"Duplicate field.");
        }
        return fields;
    }
    private static String field(Map<String,String> f,String key) { return f.getOrDefault(key,""); }
    private String token(HttpExchange x) {
        String cookies=x.getRequestHeaders().getFirst("Cookie");
        if(cookies!=null) for(String value:cookies.split(";")) {
            String c=value.trim(); String prefix=sessionCookie()+"=";
            if(c.startsWith(prefix)) return c.substring(prefix.length());
        }
        return "";
    }
    private WebSession current(HttpExchange x) {
        String token=token(x); WebSession s=sessions.get(token);
        if(s!=null && (!s.principal.active()||Instant.now().isAfter(s.expires))) {
            sessions.remove(token,s); auth.logout(s.principal); return null;
        }
        if(s!=null) s.expires=Instant.now().plusSeconds(SESSION_SECONDS);
        return s;
    }
    private Session require(HttpExchange x,Role role) {
        WebSession s=current(x);
        if(s==null || s.principal.role()!=role) {
            String actor=s==null?"anonymous":s.principal.username();
            store.transact(tx -> { tx.audit(AuditEvent.of(actor,"HTTP_ACCESS","REJECTED")); return null; });
            throw new HttpError(s==null?401:403,s==null?"Please sign in.":"Access denied.");
        }
        return s.principal;
    }
    private synchronized void issue(HttpExchange x,Session s) {
        Instant now=Instant.now();
        sessions.entrySet().removeIf(e -> !e.getValue().principal.active()||now.isAfter(e.getValue().expires));
        if(sessions.size()>=(cloud()?8:MAX_SESSIONS)) { auth.logout(s); throw new HttpError(503,"Too many active sessions."); }
        byte[] bytes=new byte[32]; RANDOM.nextBytes(bytes);
        String token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessions.put(token,new WebSession(s));
        x.getResponseHeaders().set("Set-Cookie",sessionCookie()+"="+token+cookieAttributes());
    }
    private void logout(HttpExchange x) {
        WebSession old=sessions.remove(token(x));
        // Clear the browser cookie even if recording the logout fails.
        x.getResponseHeaders().set("Set-Cookie",sessionCookie()+"="+cookieAttributes()+"; Max-Age=0");
        if(old!=null) auth.logout(old.principal);
    }
    private static void method(HttpExchange x,String expected) {
        if(!x.getRequestMethod().equals(expected)) throw new HttpError(405,"Method not supported.");
    }
    private void api(HttpExchange x,String path) throws IOException {
        switch(path) {
            case "/api/config" -> {
                method(x,"GET");
                json(x,200,map("demo",demo,"cloud",cloud(),"demoAccounts",demo?demoAccounts:Map.of(),"demoPassword",demo?DEMO_PASSWORD:""));
            }
            case "/api/session" -> {
                method(x,"GET"); WebSession s=current(x);
                json(x,200,s==null?map("authenticated",false):map("authenticated",true,"username",s.principal.username(),"role",s.principal.role()));
            }
            case "/api/register" -> {
                method(x,"POST"); var f=fields(x);
                String password=field(f,"password");
                if(!password.equals(field(f,"confirm"))) throw new HttpError(400,"Passwords do not match.");
                var a=bank.register(field(f,"username"),field(f,"name"),password.toCharArray(),AccountType.valueOf(field(f,"type")));
                json(x,201,map("account",account(a)));
            }
            case "/api/login" -> {
                method(x,"POST"); var f=fields(x);
                Session s;
                try { s=auth.login(field(f,"username"),field(f,"password").toCharArray(),Role.valueOf(field(f,"role"))); }
                catch(DataAccessException e) { throw e; }
                catch(BankingException e) { throw new HttpError(401,e.getMessage()); }
                try { logout(x); issue(x,s); } catch(RuntimeException e) { auth.logout(s); throw e; }
                json(x,200,map("authenticated",true,"username",s.username(),"role",s.role()));
            }
            case "/api/logout" -> {
                method(x,"POST"); logout(x); json(x,200,map("ok",true));
            }
            case "/api/customer" -> {
                method(x,"GET"); Session s=require(x,Role.CUSTOMER);
                var d=bank.dashboard(s);
                String name=store.transact(tx->tx.userById(s.userId()).orElseThrow().name());
                json(x,200,map("account",account(d.account()),"name",name,"transactions",d.transactions().stream().map(WebMain::transaction).toList()));
            }
            case "/api/deposit","/api/withdraw","/api/transfer" -> {
                method(x,"POST"); Session s=require(x,Role.CUSTOMER); var f=fields(x);
                String amount=field(f,"amount");
                var r=switch(path) {
                    case "/api/deposit" -> bank.deposit(s,amount);
                    case "/api/withdraw" -> bank.withdraw(s,amount);
                    default -> bank.transfer(s,field(f,"recipient"),amount);
                };
                json(x,200,map("reference",r.reference(),"balance",r.newBalance()));
            }
            case "/api/statement" -> {
                method(x,"GET"); Session s=require(x,Role.CUSTOMER);
                var statement=bank.statement(s);
                if(cloud()) {
                    x.getResponseHeaders().set("Content-Disposition","attachment; filename=\"securebank-demo-statement.csv\"");
                    send(x,200,"text/csv; charset=utf-8",Reports.statementBytes(statement));
                } else {
                    Path f=reports.exportStatement(statement);
                    x.getResponseHeaders().set("Content-Disposition","attachment; filename=\""+f.getFileName()+"\"");
                    send(x,200,"text/csv; charset=utf-8",Files.readAllBytes(f));
                }
            }
            case "/api/admin" -> {
                method(x,"GET"); var d=bank.adminDashboard(require(x,Role.ADMIN));
                json(x,200,map("customers",d.customers().stream().map(c->map("username",c.username(),"name",c.name(),"account",account(c.account()),
                        "failedAttempts",c.failedAttempts(),"lockedUntil",c.lockedUntil(),"locked",c.locked())).toList(),
                        "transactionCount",d.transactionCount(),"volume",d.volume(),
                        "audit",d.audit().stream().map(e->map("id",e.id(),"timestamp",e.timestamp(),"actor",e.actor(),"action",e.action(),"result",e.result())).toList()));
            }
            case "/api/admin/unlock" -> {
                method(x,"POST"); Session s=require(x,Role.ADMIN); var f=fields(x);
                auth.unlockCustomer(s,field(f,"username")); json(x,200,map("ok",true));
            }
            case "/api/admin/summary" -> {
                method(x,"GET"); Session s=require(x,Role.ADMIN);
                var summary=bank.backupSummary(s);
                if(cloud()) {
                    x.getResponseHeaders().set("Content-Disposition","attachment; filename=\"securebank-demo-summary.ser\"");
                    send(x,200,"application/octet-stream",Reports.summaryBytes(summary));
                } else {
                    Path f=reports.exportSummary(summary);
                    x.getResponseHeaders().set("Content-Disposition","attachment; filename=\""+f.getFileName()+"\"");
                    send(x,200,"application/octet-stream",Files.readAllBytes(f));
                }
            }
            default -> throw new HttpError(404,"Not found.");
        }
    }
    private static Map<String,Object> map(Object... entries) {
        Map<String,Object> m=new LinkedHashMap<>(); for(int i=0;i<entries.length;i+=2)m.put((String)entries[i],entries[i+1]); return m;
    }
    private static Map<String,Object> account(BankService.AccountView a) {
        return map("number",a.number(),"type",a.type(),"balance",a.balance());
    }
    private static Map<String,Object> transaction(Transaction t) {
        return map("id",t.id(),"kind",t.kind(),"amount",t.amount(),"balanceAfter",t.balanceAfter(),"reference",t.reference(),"timestamp",t.timestamp());
    }
    static void json(HttpExchange x,int status,Object body) throws IOException {
        send(x,status,"application/json; charset=utf-8",Json.encode(body).getBytes(StandardCharsets.UTF_8));
    }
    static void safeError(HttpExchange x,int status,String message) {
        try { json(x,status,map("error",message)); } catch(IOException ignored) {}
    }
    static void send(HttpExchange x,int status,String type,byte[] body) throws IOException {
        x.getResponseHeaders().set("Content-Type",type); x.sendResponseHeaders(status,body.length);
        try(OutputStream out=x.getResponseBody()) { out.write(body); }
    }
}
