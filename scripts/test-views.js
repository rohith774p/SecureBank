// Dependency-free rendering smoke test. Exercises template functions, not a browser DOM.
const fs=require("node:fs"),vm=require("node:vm"),assert=require("node:assert/strict"),path=require("node:path");
const root={innerHTML:""},dialog={addEventListener(){}},toast={};
const context=vm.createContext({
 console,Intl,Date,URLSearchParams,setTimeout,clearTimeout,
 document:{querySelector(s){return s==="#app"?root:s==="#dialog"?dialog:s==="#toast"?toast:{};},addEventListener(){}},
 fetch:async url=>({ok:true,json:async()=>url.endsWith("/config")?{demo:true,demoPassword:"SecureDemo#2026",demoAccounts:{arjun:"SB"+"A".repeat(32),meera:"SB"+"B".repeat(32)}}:{authenticated:false}})
});
const source=fs.readFileSync(path.join(__dirname,"../src/main/resources/web/app.js"),"utf8");
vm.runInContext(source,context);
setImmediate(()=>{
 const outputs=vm.runInContext(`
 const outputs=[];
 outputs.push(["login",authMarkup()]);state.authPage="register";outputs.push(["registration",authMarkup()]);
 state.session={role:"CUSTOMER",username:"arjun"};state.customer={name:"Arjun <script>",account:{number:"SB"+"A".repeat(32),type:"SAVINGS",balance:"100.00"},transactions:[{id:"abc",kind:"DEPOSIT",amount:"100.00",balanceAfter:"100.00",reference:"ref",timestamp:"2026-12-26T09:00:00Z"}]};
 for(const n of customerNav){state.page=n[0];render();outputs.push([n[0],app.innerHTML]);}
 state.session={role:"ADMIN",username:"admin"};state.admin={customers:[{username:"arjun",name:"Arjun <script>",account:{number:"SB...AAAAAA",type:"SAVINGS",balance:"100.00"},locked:true,lockedUntil:"2026-12-26T09:00:00Z",failedAttempts:5}],transactionCount:1,volume:"100.00",audit:[{actor:"arjun",action:"LOGIN",result:"LOCKED",timestamp:"2026-12-26T09:00:00Z"}]};
 for(const n of adminNav){state.page=n[0];render();outputs.push(["admin "+n[0],app.innerHTML]);}
 outputs
 `,context);
 for(const [page,html] of outputs){assert.ok(html.length>200,page);assert.ok(!html.includes("<script>"),page+" unsafe data");assert.ok(!html.includes("undefined"),page+" undefined");console.log("PASS: template "+page);}
 console.log("All view templates rendered without runtime exceptions (DOM stubs, not visual browser testing).");
});
