"use strict";
const app = document.querySelector("#app");
const dialog = document.querySelector("#dialog");
const dialogContent = document.querySelector("#dialog-content");
const state = { config: {}, session: null, customer: null, admin: null, page: "overview", authPage: "login", role: "CUSTOMER",
  search: "", kind: "ALL", sort: "NEWEST", date: "", adminSearch: "", auditSearch: "", auditResult: "ALL" };
const labels = {DEPOSIT:"Deposit",WITHDRAWAL:"Withdrawal",TRANSFER_IN:"Transfer in",TRANSFER_OUT:"Transfer out"};
const customerNav = [["overview","◫","Overview"],["account","▣","Account details"],["deposit","↓","Deposit"],["withdraw","↑","Withdraw"],["transfer","⇄","Transfer funds"],["history","≡","Transactions"],["statement","▤","Statements"],["security","◇","Security"],["about","⌘","Project details"]];
const adminNav = [["overview","◫","Overview"],["customers","▥","Accounts"],["audit","≡","Security audit"],["locked","◇","Locked accounts"],["reports","▤","Reports"],["about","⌘","Project details"]];
const money = value => new Intl.NumberFormat("en-IN",{style:"currency",currency:"INR",minimumFractionDigits:2,maximumFractionDigits:2}).format(Number(value));
const numeric = value => Number(value);
const escape = value => String(value ?? "").replace(/&/g,"&amp;").replace(/</g,"&lt;").replace(/>/g,"&gt;").replace(/"/g,"&quot;").replace(/'/g,"&#39;");
const timestamp = value => value ? new Date(value).toLocaleString("en-IN",{day:"2-digit",month:"short",year:"numeric",hour:"2-digit",minute:"2-digit"}) : "—";
const shortId = value => String(value ?? "").slice(0,8).toUpperCase();
const isCredit = t => t.kind==="DEPOSIT"||t.kind==="TRANSFER_IN";
const accountType = type => type==="SAVINGS"?"Savings":"Current";
const icon = value => '<span class="icon" aria-hidden="true">'+escape(value)+'</span>';
const brand = '<div class="brand"><span class="brand-mark">S</span><span>SecureBank</span></div>';
const pageBtn = (page,label,kind="secondary") => `<button type="button" class="button ${kind}" data-page="${escape(page)}">${escape(label)}</button>`;
const badge = (text,style="") => `<span class="badge ${style}"><span class="status-dot"></span>${escape(text)}</span>`;
const masked = number => "···· "+String(number).slice(-6);
const summary = rows => ({
  incoming: rows.filter(isCredit).reduce((s,t)=>s+Math.round(numeric(t.amount)*100),0)/100,
  outgoing: rows.filter(t=>!isCredit(t)).reduce((s,t)=>s+Math.round(numeric(t.amount)*100),0)/100
});
function toast(message,error=false){
  const el=document.querySelector("#toast"); el.textContent=message;el.className="toast show"+(error?" error":"");
  clearTimeout(toast.timer);toast.timer=setTimeout(()=>el.className="toast",4500);
}
async function api(path,fields=null) {
  const options={credentials:"same-origin",cache:"no-store",headers:{"X-SecureBank-Request":"1"}};
  if(fields!==null){options.method="POST";options.headers={"X-SecureBank-Request":"1","Content-Type":"application/x-www-form-urlencoded;charset=UTF-8"};options.body=new URLSearchParams(fields);}
  const response=await fetch("/api/"+path,options);
  const body=await response.json();
  if(!response.ok){
    if(response.status===410&&state.config.cloud){location.reload();throw new Error("Demo workspace refreshed.");}
    if(response.status===401&&state.session&&path!=="login"){state.session=null;state.customer=null;state.admin=null;render();}
    throw new Error(body.error||"Request failed.");
  }
  return body;
}
async function refresh(){
  if(!state.session)return;
  if(state.session.role==="ADMIN")state.admin=await api("admin");
  else state.customer=await api("customer");
}
async function openPage(page){
  if(!state.session)return;
  const pages=state.session.role==="ADMIN"?adminNav:customerNav;
  if(!pages.some(n=>n[0]===page))return;
  state.page=page;
  state.search="";state.kind="ALL";state.sort="NEWEST";state.date="";
  state.adminSearch="";state.auditSearch="";state.auditResult="ALL";
  try { await refresh(); render();window.scrollTo(0,0); }
  catch(e){toast(e.message,true);}
}
function showDialog(content){
  if(dialog.open)dialog.close();
  dialogContent.innerHTML=content;dialog.showModal();
}
function dialogHeader(title){return `<div class="dialog-head"><h2 id="dialog-title">${escape(title)}</h2><button type="button" aria-label="Close dialog" data-action="close-dialog">×</button></div>`;}
function formError(form,error){form.querySelector(".form-error").textContent=error;}
function field(label,id,type="text",placeholder="",extra=""){
  return `<div class="field"><label for="${id}">${label}</label><input id="${id}" name="${id}" type="${type}" placeholder="${escape(placeholder)}" ${extra}></div>`;
}
function passwordField(id,label,autocomplete){
 return `<div class="field"><label for="${id}">${label}</label><div class="password-wrap"><input id="${id}" name="${id}" type="password" maxlength="128" autocomplete="${autocomplete}" placeholder="Enter password" required><button type="button" data-action="toggle-password" data-id="${id}">Show</button></div></div>`;
}
function authMarkup(){
 const register=state.authPage==="register";
 return `<div class="auth-layout">
 <section class="auth-hero">
 ${brand}
 <div class="hero-copy"><h1>Banking, made<br><span>clear and secure.</span></h1><p>Manage accounts, move simulated money and track every transaction in one secure banking workspace.</p></div>
 <div class="hero-card" aria-hidden="true"><div class="balance-top"><span class="card-type">Savings account</span><span>SecureBank</span></div><div class="sample-balance">₹43,500.50</div><div class="chip"></div><div class="card-bottom"><span>Available balance</span><span class="mono">···· 81A7C2</span></div></div>
 <div class="hero-footer"><span>◇ &nbsp; Role-based access</span><span>◎ &nbsp; Auditable transactions</span><span>▣ &nbsp; Local banking simulator</span></div>
 </section>
 <section class="auth-pane"><div class="auth-content">
 ${badge(state.config.cloud?"Private demo workspace":state.config.demo?"Demo workspace":"MySQL workspace")}
 <h1>${register?"Create your account":"Welcome back"}</h1>
 <p class="intro">${register?"Start with a savings or current account.":"Sign in to your SecureBank workspace."}</p>
 ${register?`<form id="register-form">
 ${field("Full name","name","text","e.g. Arjun Mehta",'required maxlength="80" autocomplete="name"')}
 ${field("Username","username","text","Choose a username",'required minlength="3" maxlength="40" autocomplete="username"')}
 <div class="field"><label for="type">Account type</label><select name="type" id="type"><option value="SAVINGS">Savings — ₹500 withdrawal minimum</option><option value="CURRENT">Current — no minimum</option></select></div>
 ${passwordField("password","Password","new-password")}<small>Choose 12–128 characters.</small>
 ${passwordField("confirm","Confirm password","new-password")}
 <div class="form-error" role="alert"></div><button class="button full" type="submit">Create account →</button></form>
 <p class="switch-auth">Already registered? <button data-action="show-login">Sign in</button></p>`:
 `<div class="tabs"><button class="tab ${state.role==="CUSTOMER"?"active":""}" data-action="role" data-role="CUSTOMER">Customer</button><button class="tab ${state.role==="ADMIN"?"active":""}" data-action="role" data-role="ADMIN">Administrator</button></div>
 <form id="login-form">${field("Username","username","text","Enter username",'required maxlength="40" autocomplete="username"')}${passwordField("password","Password","current-password")}
 <div class="form-error" role="alert"></div><button class="button full" type="submit">Sign in →</button></form>
 <p class="switch-auth">New to SecureBank? <button data-action="show-register">Create account</button></p>`}
 ${state.config.demo&&!register?`<div class="demo-box"><h3>Explore with demo accounts</h3><small>Preloaded fictional accounts. Select one to fill the login form.</small><div class="demo-buttons"><button class="button secondary" data-action="demo" data-user="arjun">Arjun · Savings</button><button class="button secondary" data-action="demo" data-user="meera">Meera · Current</button><button class="button secondary" data-action="demo" data-user="admin">Administrator</button></div><small>Demo password: <span class="mono">${escape(state.config.demoPassword)}</span></small></div>`:""}
 <p class="muted" style="font-size:.75rem;margin-top:17px">Educational banking simulator. No real financial services.${state.config.cloud?" Use fictional names and passwords only. Your temporary workspace is isolated and resets after inactivity or restart.":""}</p>
 ${state.config.cloud?'<button class="button subtle" data-action="reset-demo">↻ Reset my demo workspace</button>':""}
 </div></section></div>`;
}
function pageHead(title,description,action=""){return `<div class="page-head"><div><h1>${escape(title)}</h1><p>${escape(description)}</p></div>${action}</div>`;}
function sidebar(nav){
 return `<aside class="sidebar">${brand}<nav aria-label="Main navigation"><p class="side-label">${state.session.role==="ADMIN"?"Administration":"Workspace"}</p><div class="nav-list">${nav.map(n=>`<button class="nav-button ${state.page===n[0]?"active":""}" data-page="${n[0]}" ${state.page===n[0]?'aria-current="page"':""}>${icon(n[1])}${escape(n[2])}</button>`).join("")}</div></nav><div class="sidebar-bottom"><div class="storage-card"><div><span class="status-dot"></span>${state.config.cloud?"Isolated live demo":state.config.demo?"Demo mode":"MySQL connected"}</div><p>${state.config.cloud?"Fictional data only. Resets after inactivity or restart.":state.config.demo?"Session data resets when the server stops.":"Records persist in MySQL."}</p>${state.config.cloud?'<button class="button subtle" data-action="reset-demo">↻ Reset workspace</button>':""}</div><button class="nav-button" data-action="logout">${icon("↪")}Sign out</button></div></aside>`;
}
function render(){
 if(!state.session){app.innerHTML=authMarkup();return;}
 const admin=state.session.role==="ADMIN", nav=admin?adminNav:customerNav;
 const who=admin?state.session.username:(state.customer?.name||state.session.username);
 const section=nav.find(n=>n[0]===state.page)?.[2]||"Overview";
 let html;
 if(state.page==="about")html=about();
 else if(admin)html=adminContent();
 else html=customerContent();
 app.innerHTML=`<div class="app-shell">${sidebar(nav)}<main class="main"><header class="topbar"><div class="crumb">${escape(admin?"Administration":"Banking")} <span> / </span><strong>${escape(section)}</strong></div><div class="topbar-right">${badge(state.config.demo?"Simulation":"Persistent storage")}<div class="identity"><div class="avatar">${escape(who.slice(0,2).toUpperCase())}</div><div><b>${escape(who)}</b><small>${admin?"Administrator":"Customer"}</small></div></div></div></header><div class="content">${html}</div></main></div>`;
}
function stat(label,value,caption,sign=""){return `<div class="stat"><div class="stat-top"><span>${escape(label)}</span>${icon(sign||"·")}</div><strong>${escape(value)}</strong><small>${escape(caption)}</small></div>`;}
function txList(rows){
 if(!rows.length)return '<div class="empty">No transactions yet.</div>';
 return `<div class="tx-list">${rows.map(t=>`<div class="tx-item"><div class="tx-left"><div class="tx-icon ${isCredit(t)?"":"out"}">${isCredit(t)?"↓":"↑"}</div><div><b>${labels[t.kind]}</b><small>${escape(timestamp(t.timestamp))}</small></div></div><div class="tx-amount ${isCredit(t)?"positive":"negative"}">${isCredit(t)?"+":"−"}${money(t.amount)}</div></div>`).join("")}</div>`;
}
function chart(rows){
 const recent=rows.slice(0,10).reverse();
 if(!recent.length)return '<div class="empty">Your transaction chart will appear after your first transaction.</div>';
 const max=Math.max(...recent.map(t=>numeric(t.amount)));
 return `<div class="chart" role="img" aria-label="Last ${recent.length} transaction amounts">${recent.map(t=>`<div class="chart-bar ${isCredit(t)?"":"out"}" title="${escape(labels[t.kind]+" · "+money(t.amount))}"><div style="height:${Math.max(5,numeric(t.amount)/max*100).toFixed(1)}%"></div></div>`).join("")}</div><div class="chart-axis"><span>Oldest</span><span>Latest</span></div><div class="legend"><span><i></i>Money in</span><span><i class="out"></i>Money out</span></div>`;
}
function accountBalance(a){
 return `<div class="balance-card"><div class="balance-top"><span>Available balance</span>${badge("Active","ok")}</div><div class="amount">${money(a.balance)}</div><span class="muted">${accountType(a.type)} account · INR</span><div class="account-footer"><div><small>Account number</small><div class="copy-line"><b class="mono">${escape(masked(a.number))}</b><button class="button subtle" data-action="copy-account" title="Copy full account number">Copy</button></div></div><div><small>Account holder</small><b>${escape(state.customer.name)}</b></div></div></div>`;
}
function actionCard(page,symbol,title,description){
 return `<button class="action-card" data-page="${page}"><span class="action-icon">${symbol}</span><span>${title}</span><small>${description}</small></button>`;
}
function overview(){
 const c=state.customer,a=c.account,rows=c.transactions,totals=summary(rows);
 return pageHead("Hello, "+c.name.split(" ")[0]+".","Here’s what’s happening with your account.",pageBtn("transfer","Transfer funds →",""))+
 `<div class="grid-two">${accountBalance(a)}<section class="panel"><div class="panel-header"><div><h2>Quick actions</h2><p>Manage your money</p></div></div><div class="quick-actions">
 ${actionCard("deposit","↓","Deposit","Add funds")}${actionCard("withdraw","↑","Withdraw","Take funds out")}${actionCard("transfer","⇄","Transfer","Send to an account")}${actionCard("statement","▤","Statement","Export records")}</div></section></div>
 <div class="stats">${stat("Money in",money(totals.incoming),"All incoming transactions","↓")}${stat("Money out",money(totals.outgoing),"All outgoing transactions","↑")}${stat("Transactions",String(rows.length),"Recorded account activity","≡")}</div>
 <div class="activity-wrap"><section class="panel"><div class="panel-header"><div><h2>Activity</h2><p>Last ${Math.min(rows.length,10)} transaction amounts</p></div></div>${chart(rows)}</section>
 <section class="panel"><div class="panel-header"><div><h2>Recent transactions</h2><p>Latest account activity</p></div>${pageBtn("history","View all","subtle")}</div>${txList(rows.slice(0,5))}</section></div>`;
}
function accountDetails(){
 const a=state.customer.account;
 return pageHead("Account details","Your account information and banking rules.")+`<div class="grid-two">${accountBalance(a)}<section class="panel"><div class="panel-header"><h2>Account information</h2></div><div class="account-summary"><div><span>Account holder</span><b>${escape(state.customer.name)}</b></div><div><span>Account number</span><b class="mono">${escape(a.number)}</b></div><div><span>Type</span><b>${accountType(a.type)}</b></div><div><span>Minimum withdrawal balance</span><b>${money(a.type==="SAVINGS"?500:0)}</b></div><div><span>Currency</span><b>INR</b></div></div><button class="button secondary full" style="margin-top:15px" data-action="copy-account">Copy account number</button></section></div>`;
}
function moneyForm(kind){
 const a=state.customer.account,transfer=kind==="transfer",verb=kind==="deposit"?"Deposit":kind==="withdraw"?"Withdraw":"Transfer funds";
 return pageHead(verb,kind==="deposit"?"Add simulated funds to your account.":kind==="withdraw"?"Withdraw simulated funds within your account limit.":"Send simulated money to another SecureBank customer.")+
 `<div class="form-layout"><section class="panel form-panel"><h2>${verb} details</h2><p>${transfer?"Enter the recipient’s complete account number and amount.":"Enter the amount you want to "+kind+"."}</p><form id="money-form" data-kind="${kind}">
 ${transfer?field("Recipient account number","recipient","text","SB…",'required maxlength="34" autocomplete="off"'):""}
 ${transfer&&state.config.demo?`<div class="notice" style="margin-bottom:15px">Demo recipient: ${Object.entries(state.config.demoAccounts).filter(([u])=>u!==state.session.username).map(([u,n])=>`<button type="button" class="button subtle" data-action="recipient" data-number="${escape(n)}">${escape(u)} · ${escape(masked(n))}</button>`).join("")}</div>`:""}
 <div class="field"><label for="amount">Amount (INR)</label><div class="amount-input"><span>₹</span><input id="amount" name="amount" inputmode="decimal" placeholder="0.00" required maxlength="15" autocomplete="off"></div></div>
 <div class="presets">${[500,1000,2500,5000].map(v=>`<button type="button" class="button secondary" data-action="preset" data-amount="${v}">${money(v)}</button>`).join("")}</div>
 <div class="form-error" role="alert"></div><button type="submit" class="button full">Review ${kind} →</button></form></section>
 <aside class="panel"><h2 style="margin-bottom:14px">From your account</h2><div class="account-summary"><div><span>Account</span><b>${accountType(a.type)} · ${escape(masked(a.number))}</b></div><div><span>Available balance</span><b>${money(a.balance)}</b></div><div><span>Minimum retained</span><b>${money(a.type==="SAVINGS"?500:0)}</b></div></div><div class="notice" style="margin-top:20px">${kind==="deposit"?"Deposits are simulated. No external payment is collected.":a.type==="SAVINGS"?"Savings accounts must retain ₹500 after withdrawals or outgoing transfers.":"Current accounts must not have a negative balance."}</div></aside></div>`;
}
function txRows(rows,details=true){
 if(!rows.length)return '<tr><td colspan="5" class="empty">No matching transactions.</td></tr>';
 return rows.map(t=>`<tr><td><div class="tx-left"><span class="tx-icon ${isCredit(t)?"":"out"}">${isCredit(t)?"↓":"↑"}</span><span>${escape(labels[t.kind])}<br><span class="mono muted">${shortId(t.id)}</span></span></div></td><td>${escape(timestamp(t.timestamp))}</td><td class="num ${isCredit(t)?"positive":"negative"}">${isCredit(t)?"+":"−"}${money(t.amount)}</td><td class="num">${money(t.balanceAfter)}</td>${details?`<td class="num"><button class="button subtle" data-action="transaction" data-id="${escape(t.id)}">Details</button></td>`:""}</tr>`).join("");
}
function filtered(){
 let rows=state.customer.transactions.filter(t=>(state.kind==="ALL"||t.kind===state.kind)&&(!state.date||t.timestamp.slice(0,10)===state.date)&&
 (!state.search||[t.id,t.reference,labels[t.kind]].some(s=>s.toLowerCase().includes(state.search.toLowerCase()))));
 if(state.sort==="OLDEST")rows=rows.slice().reverse();
 if(state.sort==="AMOUNT")rows=rows.slice().sort((a,b)=>numeric(b.amount)-numeric(a.amount));
 return rows;
}
function transactionTable(rows,details=true){
 return `<div class="table-wrap"><table><thead><tr><th>Transaction</th><th>Date & time</th><th class="num">Amount</th><th class="num">Balance after</th>${details?'<th class="num">Receipt</th>':''}</tr></thead><tbody id="transaction-rows">${txRows(rows,details)}</tbody></table></div>`;
}
function history(){
 return pageHead("Transaction history","Search, filter and inspect every posted transaction.",pageBtn("statement","Export statement"))+
 `<section class="panel"><div class="panel-header"><h2>All transactions</h2><span id="history-count" class="muted">${filtered().length} records</span></div><div class="filter-row">
 <div class="field"><label for="tx-search">Search</label><input id="tx-search" placeholder="ID, reference or type" value="${escape(state.search)}"></div>
 <div class="field"><label for="tx-kind">Type</label><select id="tx-kind"><option value="ALL">All types</option>${Object.entries(labels).map(([k,v])=>`<option value="${k}" ${state.kind===k?"selected":""}>${v}</option>`).join("")}</select></div>
 <div class="field"><label for="tx-sort">Sort</label><select id="tx-sort"><option value="NEWEST" ${state.sort==="NEWEST"?"selected":""}>Newest first</option><option value="OLDEST" ${state.sort==="OLDEST"?"selected":""}>Oldest first</option><option value="AMOUNT" ${state.sort==="AMOUNT"?"selected":""}>Highest amount</option></select></div>
 <div class="field"><label for="tx-date">Date (UTC)</label><input id="tx-date" type="date" value="${escape(state.date)}"></div></div>${transactionTable(filtered())}</section>`;
}
function statement(){
 const c=state.customer;
 return pageHead("Account statements","Download an authorized statement of your complete account history.",'<a href="/api/statement" class="button" download>↓ Download CSV</a>')+
 `<div class="stats">${stat("Closing balance",money(c.account.balance),"As of latest refresh","▣")}${stat("Account type",accountType(c.account.type),"Simulated INR account")}${stat("Total transactions",String(c.transactions.length),"CSV includes all records","≡")}</div>
 <section class="panel"><div class="panel-header"><div><h2>Statement preview</h2><p>${escape(c.name)} · ${escape(masked(c.account.number))}</p></div></div>${transactionTable(c.transactions,false)}</section>`;
}
function security(){
 return pageHead("Account security","Security controls applied by the Java backend.")+
 `<div class="notice ok">Your current session is authenticated. It expires after 30 minutes of inactivity.</div><div class="security-grid">
 <section class="panel"><h3>${icon("◇")}Password protection</h3><p>PBKDF2-HMAC-SHA256 with a random salt and 600,000 iterations. Passwords are not stored in plaintext.</p></section>
 <section class="panel"><h3>${icon("▣")}Account lockout</h3><p>Five failed login attempts temporarily lock new sign-ins for 15 minutes. Administrators may unlock customers.</p></section>
 <section class="panel"><h3>${icon("◎")}Authorized operations</h3><p>The server checks your role and account ownership before handling transactions and statements.</p></section>
 <section class="panel"><h3>${icon("≡")}Audit trail</h3><p>Successful and rejected banking activities are recorded in the storage layer and local audit mirror.</p></section></div>`;
}
function customerContent(){
 if(!state.customer)return '<div class="empty">Loading account…</div>';
 switch(state.page){
 case "account":return accountDetails();
 case "deposit":case "withdraw":case "transfer":return moneyForm(state.page);
 case "history":return history();
 case "statement":return statement();
 case "security":return security();
 default:return overview();
 }
}
function auditClass(result){return result==="SUCCESS"?"ok":result==="LOCKED"?"warn":result==="REJECTED"?"alert":"warn";}
function auditRows(rows){
 if(!rows.length)return '<tr><td colspan="4" class="empty">No matching audit events.</td></tr>';
 return rows.map(e=>`<tr><td>${escape(timestamp(e.timestamp))}</td><td>${escape(e.actor)}</td><td>${escape(e.action.replaceAll("_"," "))}</td><td>${badge(e.result,auditClass(e.result))}</td></tr>`).join("");
}
function auditTable(rows){return `<div class="table-wrap"><table><thead><tr><th>Timestamp</th><th>Actor</th><th>Activity</th><th>Result</th></tr></thead><tbody id="audit-rows">${auditRows(rows)}</tbody></table></div>`;}
function adminOverview(){
 const d=state.admin,locked=d.customers.filter(c=>c.locked).length,failed=d.audit.filter(e=>e.action==="LOGIN"&&e.result!=="SUCCESS").length;
 return pageHead("Security overview","Monitor simulated accounts, transactions and recent security activity.")+
 `<div class="stats admin-stats">${stat("Customers",String(d.customers.length),"Registered accounts","▥")}${stat("Transactions",String(d.transactionCount),"Transfers counted once","⇄")}${stat("Transaction volume",money(d.volume),"Recorded simulated movement","₹")}${stat("Locked accounts",String(locked),"Currently locked","◇")}</div>
 <div class="grid-two"><section class="panel"><div class="panel-header"><div><h2>Account composition</h2><p>Accounts by type</p></div>${pageBtn("customers","View accounts","subtle")}</div><div class="account-summary"><div><span>Savings accounts</span><b>${d.customers.filter(c=>c.account.type==="SAVINGS").length}</b></div><div><span>Current accounts</span><b>${d.customers.filter(c=>c.account.type==="CURRENT").length}</b></div><div><span>Total balances</span><b>${money(d.customers.reduce((s,c)=>s+Math.round(numeric(c.account.balance)*100),0)/100)}</b></div></div></section>
 <section class="panel"><div class="panel-header"><div><h2>Login monitoring</h2><p>Most recent 50 audit events</p></div></div><div class="account-summary"><div><span>Failed / locked logins</span><b>${failed}</b></div><div><span>Active lockouts</span><b>${locked}</b></div><div><span>Audit events loaded</span><b>${d.audit.length}</b></div></div>${pageBtn("audit","Open security audit","subtle")}</section></div>
 <section class="panel"><div class="panel-header"><h2>Recent security activity</h2>${pageBtn("audit","View all","subtle")}</div>${auditTable(d.audit.slice(0,8))}</section>`;
}
function visibleCustomers(locked=false){
 return state.admin.customers.filter(c=>(!locked||c.locked)&&(!state.adminSearch||[c.name,c.username,c.account.number,c.account.type].some(v=>v.toLowerCase().includes(state.adminSearch.toLowerCase()))));
}
function customerRows(rows){
 if(!rows.length)return '<tr><td colspan="6" class="empty">No matching accounts.</td></tr>';
 return rows.map(c=>`<tr><td><b>${escape(c.name)}</b><br><small>${escape(c.username)}</small></td><td><span class="mono">${escape(c.account.number)}</span></td><td>${accountType(c.account.type)}</td><td class="num">${money(c.account.balance)}</td><td>${badge(c.locked?"Locked":"Active",c.locked?"alert":"ok")}${c.locked?`<br><small>${escape(timestamp(c.lockedUntil))}</small>`:""}</td><td class="num">${c.locked?`<button class="button secondary" data-action="unlock" data-user="${escape(c.username)}">Unlock</button>`:"—"}</td></tr>`).join("");
}
function customers(locked=false){
 const rows=visibleCustomers(locked);
 return pageHead(locked?"Locked accounts":"Account management",locked?"Review active customer lockouts and restore access.":"View registered customers and masked account details.")+
 `<section class="panel"><div class="panel-header"><h2>${locked?"Active lockouts":"Customer accounts"}</h2><span class="muted" id="customers-count">${rows.length} accounts</span></div><div class="filter-row"><div class="field"><label for="admin-search">Search customers</label><input id="admin-search" placeholder="Name, username, masked number or type" value="${escape(state.adminSearch)}"></div></div><div class="table-wrap"><table><thead><tr><th>Customer</th><th>Account</th><th>Type</th><th class="num">Balance</th><th>Status</th><th class="num">Action</th></tr></thead><tbody id="customer-rows">${customerRows(rows)}</tbody></table></div></section>`;
}
function filteredAudit(){
 return state.admin.audit.filter(e=>(state.auditResult==="ALL"||e.result===state.auditResult)&&(!state.auditSearch||[e.actor,e.action,e.result].some(v=>v.toLowerCase().includes(state.auditSearch.toLowerCase()))));
}
function audit(){
 return pageHead("Security audit","Review the latest 50 recorded security and banking events.",'<button class="button secondary" data-action="refresh">↻ Refresh</button>')+
 `<section class="panel"><div class="filter-row"><div class="field"><label for="audit-search">Search audit events</label><input id="audit-search" placeholder="Actor or activity" value="${escape(state.auditSearch)}"></div><div class="field"><label for="audit-result">Result</label><select id="audit-result">${["ALL","SUCCESS","REJECTED","LOCKED","UNCERTAIN"].map(v=>`<option value="${v}" ${state.auditResult===v?"selected":""}>${v==="ALL"?"All results":v}</option>`).join("")}</select></div></div>${auditTable(filteredAudit())}</section>`;
}
function adminReports(){
 return pageHead("Reports","Generate a serialized aggregate account summary.")+
 `<div class="grid-two"><section class="panel"><div class="panel-header"><div><h2>Account summary</h2><p>Contains aggregate counts only; no customer IDs, passwords or balances.</p></div></div><div class="account-summary"><div><span>Savings accounts</span><b>${state.admin.customers.filter(c=>c.account.type==="SAVINGS").length}</b></div><div><span>Current accounts</span><b>${state.admin.customers.filter(c=>c.account.type==="CURRENT").length}</b></div></div><a class="button" style="margin-top:20px" href="/api/admin/summary" download>↓ Download .ser summary</a></section><section class="panel"><h2>File handling</h2><p class="muted" style="margin:10px 0">The Java Reports module writes the summary using ObjectOutputStream. This is an educational serialization demonstration, not a restorable data backup.</p></section></div>`;
}
function adminContent(){
 if(!state.admin)return '<div class="empty">Loading administration…</div>';
 switch(state.page){case "customers":return customers();case "locked":return customers(true);case "audit":return audit();case "reports":return adminReports();default:return adminOverview();}
}
function about(){
 return pageHead("Project details","Core Java, web development, DBMS and cybersecurity.")+
 `<section class="panel"><h2>Application architecture</h2><div class="architecture"><div class="arch-node"><b>Browser</b><small>HTML · CSS · JavaScript</small></div><div class="arch-node"><b>HTTP API</b><small>Core Java HttpServer</small></div><div class="arch-node"><b>Services</b><small>AuthService · BankService</small></div><div class="arch-node"><b>Repository</b><small>${state.config.demo?"HashMap · ArrayList":"JDBC · MySQL"}</small></div></div><p class="muted">The same OOP banking logic powers the console and browser interfaces. Every money movement is validated and executed on the server.</p></section>
 <div class="security-grid"><section class="panel"><h3>Object-oriented design</h3><p>BankAccount abstraction, SavingsAccount and CurrentAccount subclasses, BankingOperations interface and private balances.</p></section><section class="panel"><h3>Financial consistency</h3><p>BigDecimal calculations, custom exceptions, atomic transfer, matched references and database rollback.</p></section><section class="panel"><h3>Persistence & files</h3><p>JDBC prepared statements, MySQL InnoDB, CSV files, audit logs and aggregate serialization.</p></section><section class="panel"><h3>Security boundaries</h3><p>${state.config.cloud?"HTTPS-hosted, isolated temporary demo with secure session cookies and bounded requests.":"Loopback server with server-managed session cookie."} Role checks, input validation and salted password hashing. Not a production bank.</p></section></div>`;
}
function receipt(reference,balance){
 showDialog(dialogHeader("Transaction complete")+`<div class="receipt-icon">✓</div><h2>Successfully posted</h2><p class="muted">Your simulated balance has been updated.</p><div class="detail-list"><div><span>Reference</span><b class="mono">${escape(reference)}</b></div><div><span>New balance</span><b>${money(balance)}</b></div></div><div class="dialog-actions"><button class="button secondary" data-action="close-dialog">Done</button><button class="button" data-action="history-dialog">View transactions</button></div>`);
}
function editTx(t){
 showDialog(dialogHeader(labels[t.kind])+`<div class="detail-list"><div><span>Amount</span><b class="${isCredit(t)?"positive":"negative"}">${isCredit(t)?"+":"−"}${money(t.amount)}</b></div><div><span>Balance after</span><b>${money(t.balanceAfter)}</b></div><div><span>Timestamp</span><b>${escape(timestamp(t.timestamp))}</b></div><div><span>Transaction ID</span><b class="mono">${escape(t.id)}</b></div><div><span>Reference</span><b class="mono">${escape(t.reference)}</b></div></div><div class="dialog-actions"><button class="button" data-action="close-dialog">Close</button></div>`);
}
let pending=null;
document.addEventListener("submit",async e=>{
 const form=e.target;if(!form.matches("#login-form,#register-form,#money-form"))return;
 e.preventDefault();formError(form,"");
 const values=Object.fromEntries(new FormData(form));const button=form.querySelector('button[type="submit"]');
 try {
  if(form.id==="money-form"){
   if(!/^\d{1,12}(\.\d{1,2})?$/.test(values.amount)||numeric(values.amount)<=0)throw new Error("Enter a positive INR amount with up to two decimal places.");
   const kind=form.dataset.kind;
   if(kind==="transfer"&&!/^SB[0-9a-f]{32}$/i.test(values.recipient.trim()))throw new Error("Enter a valid full recipient account number.");
   pending={kind,fields:values};
   showDialog(dialogHeader("Confirm "+kind)+`<div class="detail-list"><div><span>Amount</span><b>${money(values.amount)}</b></div>${kind==="transfer"?`<div><span>Recipient</span><b class="mono">${escape(values.recipient)}</b></div>`:""}<div><span>Account</span><b>${escape(masked(state.customer.account.number))}</b></div></div><p class="muted">Confirm this simulated transaction.</p><div class="form-error" id="dialog-error" role="alert"></div><div class="dialog-actions"><button class="button secondary" data-action="close-dialog">Cancel</button><button class="button" data-action="confirm-money">Confirm ${kind}</button></div>`);
   return;
  }
  button.disabled=true;
  if(form.id==="register-form"){
   if(values.password.length<12||values.password.length>128)throw new Error("Password must contain 12–128 characters.");
   if(values.password!==values.confirm)throw new Error("Passwords do not match.");
   await api("register",values);state.authPage="login";state.role="CUSTOMER";render();toast("Account created. Sign in with your new credentials.");
   document.querySelector("#username").value=values.username;
  }else{
   const session=await api("login",{...values,role:state.role});
   state.session=session;state.page="overview";
   try{await refresh();render();toast("Signed in successfully.");}
   catch(err){state.session=null;state.customer=null;state.admin=null;try{await api("logout",{});}catch{}render();toast(err.message,true);}
  }
 }catch(error){formError(form,error.message);}
 finally{button.disabled=false;}
});
document.addEventListener("click",async e=>{
 const button=e.target.closest("button[data-action],button[data-page]");if(!button)return;
 if(button.dataset.page){await openPage(button.dataset.page);return;}
 const action=button.dataset.action;
 try{
  switch(action){
   case "role":state.role=button.dataset.role;render();break;
   case "show-register":state.authPage="register";render();break;
   case "show-login":state.authPage="login";render();break;
   case "demo":state.role=button.dataset.user==="admin"?"ADMIN":"CUSTOMER";render();document.querySelector("#username").value=button.dataset.user;document.querySelector("#password").value=state.config.demoPassword;document.querySelector("#login-form button[type=submit]").focus();break;
   case "toggle-password":{const input=document.getElementById(button.dataset.id);input.type=input.type==="password"?"text":"password";button.textContent=input.type==="password"?"Show":"Hide";break;}
   case "reset-demo":showDialog(dialogHeader("Reset your demo workspace?")+'<p class="muted">This removes your temporary accounts, transactions and audit history, restoring the fictional demo accounts.</p><div class="dialog-actions"><button class="button secondary" data-action="close-dialog">Cancel</button><button class="button danger" data-action="confirm-reset">Reset demo</button></div>');break;
   case "confirm-reset":button.disabled=true;try{await api("reset-demo",{});location.reload();}catch(err){button.disabled=false;throw err;}break;
   case "logout":button.disabled=true;try{await api("logout",{});}finally{state.session=null;state.customer=null;state.admin=null;state.authPage="login";state.role="CUSTOMER";render();toast("Signed out.");}break;
   case "copy-account":await navigator.clipboard.writeText(state.customer.account.number);toast("Full account number copied.");break;
   case "recipient":document.querySelector("#recipient").value=button.dataset.number;break;
   case "preset":document.querySelector("#amount").value=button.dataset.amount;break;
   case "close-dialog":pending=null;dialog.close();break;
   case "history-dialog":dialog.close();await openPage("history");break;
   case "transaction":{const t=state.customer.transactions.find(t=>t.id===button.dataset.id);if(t)editTx(t);break;}
   case "confirm-money":{
    if(!pending||button.disabled)return;button.disabled=true;const p=pending;pending=null;
    try{
      const result=await api(p.kind,p.fields);
      receipt(result.reference,result.balance);toast("Transaction completed.");
      try{await refresh();render();}catch(refreshError){toast("Transaction completed. Refresh your dashboard to see the updated balance.",true);}
    }catch(err){pending=p;document.querySelector("#dialog-error").textContent=err.message;button.disabled=false;}
    break;}
   case "refresh":await refresh();render();toast("Dashboard updated.");break;
   case "unlock":{
    const username=button.dataset.user;showDialog(dialogHeader("Unlock customer?")+`<p>Restore login access for <strong>${escape(username)}</strong>?</p><div class="form-error" id="dialog-error"></div><div class="dialog-actions"><button class="button secondary" data-action="close-dialog">Cancel</button><button class="button" data-action="confirm-unlock" data-user="${escape(username)}">Unlock account</button></div>`);break;}
   case "confirm-unlock":button.disabled=true;try{await api("admin/unlock",{username:button.dataset.user});dialog.close();await refresh();render();toast("Customer unlocked.");}catch(err){const target=document.querySelector("#dialog-error");if(target)target.textContent=err.message;else toast(err.message,true);button.disabled=false;}break;
  }
 }catch(error){toast(error.message,true);}
});
document.addEventListener("input",e=>{
 switch(e.target.id){
 case "tx-search":state.search=e.target.value;break;
 case "tx-kind":state.kind=e.target.value;break;
 case "tx-sort":state.sort=e.target.value;break;
 case "tx-date":state.date=e.target.value;break;
 case "admin-search":state.adminSearch=e.target.value;document.querySelector("#customer-rows").innerHTML=customerRows(visibleCustomers(state.page==="locked"));document.querySelector("#customers-count").textContent=visibleCustomers(state.page==="locked").length+" accounts";return;
 case "audit-search":state.auditSearch=e.target.value;document.querySelector("#audit-rows").innerHTML=auditRows(filteredAudit());return;
 case "audit-result":state.auditResult=e.target.value;document.querySelector("#audit-rows").innerHTML=auditRows(filteredAudit());return;
 default:return;
 }
 const rows=filtered();document.querySelector("#transaction-rows").innerHTML=txRows(rows);document.querySelector("#history-count").textContent=rows.length+" records";
});
dialog.addEventListener("cancel",e=>{if(dialog.querySelector("button:disabled"))e.preventDefault();else pending=null;});
(async()=>{
 try{
 state.config=await api("config");const session=await api("session");
 if(session.authenticated){state.session=session;await refresh();} render();
 }catch(error){app.innerHTML='<main class="loading-screen">'+brand+'<p>Unable to connect to SecureBank. Make sure the Java server is running.</p><button class="button" id="retry">Retry</button></main>';document.querySelector("#retry").addEventListener("click",()=>location.reload());}
})();
