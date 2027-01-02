/** Focused local RFID dashboard smoke. No private rows, tokens or files saved. */
"use strict";
const { chromium } = require("playwright");
const env=process.env;
const base=new URL("http://localhost:5173/");
const apiBase=new URL("http://localhost:8888/api/");
const code=(env.CLAMOTAG_TEST_CLIENT_CODE||"").trim();
const date=(env.CLAMOTAG_REPORT_DATE||"").trim();
const excluded=(env.CLAMOTAG_DIAGNOSTIC_LOCATION||"").trim();
const own=(env.CLAMOTAG_EXPECTED_OWN_LOCATION||"").trim();
let browser,stage="preflight";
class Failure extends Error {}
function check(ok,msg){if(!ok)throw new Failure(msg);}
function wait(page,path,method="GET",match=()=>true){
  return page.waitForResponse(r=>{const u=new URL(r.url());return ["localhost","127.0.0.1"].includes(u.hostname)
    &&u.pathname.endsWith("/"+path)&&r.request().method()===method&&match(u);},{timeout:120000});
}
async function json(res,label){check(res.ok(),label+" HTTP "+res.status());return res.json();}
async function request(context,user,path,params={},selected=code){
  const u=new URL(path,apiBase);
  check(u.origin===apiBase.origin,"Unexpected API origin");
  for(const [k,v] of Object.entries(params))if(v!==null&&v!==undefined)u.searchParams.set(k,String(v));
  const headers={authorization:"Bearer "+user.accessToken,accept:"application/json"};
  if(selected)headers["x-client-code"]=selected;
  return context.request.get(u.href,{headers,maxRedirects:0,timeout:120000});
}
async function login(context,kind){
  const page=await context.newPage(), master=kind==="MASTER";
  await page.goto(new URL("login",base).href);
  await page.getByRole("tab",{name:master?"Master Admin":"Tenant Login",exact:true}).click();
  await page.locator("#login-email").fill(env["CLAMOTAG_"+kind+"_USER"]);
  await page.locator("#login-password").fill(env["CLAMOTAG_"+kind+"_PASSWORD"]);
  if(!master)await page.locator("#client-code").fill(code);
  const [res]=await Promise.all([wait(page,"auth/login","POST"),page.getByRole("button",{name:"Sign In",exact:true}).click()]);
  const user=(await json(res,kind+" login"))?.data;
  check(user?.accessToken && (master?user.userType==="MASTERADMIN":kind==="TENANT"?user.userType==="SUPERADMIN":
    !["MASTERADMIN","SUPERADMIN"].includes(user.userType)&&Number(user.companyId)>0),
    "Unexpected account role");
  if(!master)check(String(user.clientCode)===code&&Number(user.tenantId)>0,"Tenant mismatch");
  console.log("PASS",kind,"login");
  return {user,page};
}
const legacy=["dashboard-summary/fast","debug/latest-activeunits-date","total-deployed-locations","total-active-devices",
  "total-punches","overall-active-staff","DashboardSummary","location-details","device-status-summary","device-summary",
  "device-details","punch-details","staff-details","staff-lists","attendance-trend","punch-trends","location-overview",
  "punch-summary","staff-summary","staff-summary-full","performance/top","performance/low","performance/compliance"];
async function main(){
  check(env.CLAMOTAG_ISOLATED_DB==="YES"&&code&&excluded&&/^\d{4}-\d{2}-\d{2}$/.test(date),
    "Missing isolated-local preconditions");
  browser=await chromium.launch({headless:env.CLAMOTAG_HEADED!=="1"});
  const tc=await browser.newContext();
  stage="Tenant wide dashboard and verified source";
  const {user:tenant}=await login(tc,"TENANT");
  const mapping=await json(await request(tc,tenant,"report-location-config/locations",
    {tenantId:tenant.tenantId,q:excluded,page:0,size:100}),"Ownership");
  const other=mapping.rows.filter(r=>r.location===excluded&&r.status==="ACTIVE");
  check(mapping.total<=100&&other.length===1,"Excluded source must have exactly one verified active owner");
  const fast=await json(await request(tc,tenant,"dashboard-summary/fast",{start:date,end:date}),"Tenant fast");
  check(Array.isArray(fast.locationOverview)&&Number.isFinite(fast.totalPunches),"Tenant dashboard contract mismatch");
  console.log("PASS Tenant wide dashboard summary");
  await tc.close();

  const mc=await browser.newContext();
  stage="Master existing global and chosen tenant path";
  const {user:master}=await login(mc,"MASTER");
  const global=await json(await request(mc,master,"dashboard-summary/fast",{start:date,end:date},null),"Master global fast");
  const selected=await json(await request(mc,master,"dashboard-summary/fast",{start:date,end:date}),"Master selected fast");
  check(Array.isArray(global.locationOverview)&&selected.totalPunches===fast.totalPunches,"Master dashboard contract or selected parity mismatch");
  console.log("PASS Master global and selected tenant dashboard summary parity");
  await mc.close();

  const rc=await browser.newContext();
  stage="Same-client company/branch restricted login";
  const {user,page}=await login(rc,"RESTRICTED");
  check(String(user.tenantId)===String(tenant.tenantId),"Restricted tenant mismatch");
  check(Number(user.companyId)!==Number(other[0].companyId)||
    (user.userType!=="COMPANY_ADMIN"&&Number(user.branchId)>0&&Number(user.branchId)!==Number(other[0].branchId)),
    "Excluded location is not outside restricted scope");
  stage="New scoped dashboard UI";
  await page.waitForURL(u=>u.pathname!=="/login",{timeout:120000});
  const initial=wait(page,"dashboard-summary/scoped").catch(()=>null);
  await page.goto(new URL("index",base).href);
  const heading=page.getByRole("heading",{name:/^(Company|Branch) dashboard$/});
  await heading.waitFor({state:"visible",timeout:120000});
  const first=await initial;
  check(first,"No scoped dashboard request");
  check(first.ok(),"Initial scoped dashboard HTTP "+first.status()+" (requires Main module view permission)");
  const from=page.locator("#scoped-dashboard-from"),to=page.locator("#scoped-dashboard-to");
  let res=first;
  if(await from.inputValue()!==date||await to.inputValue()!==date){
    await from.fill(date);await to.fill(date);
    [res]=await Promise.all([wait(page,"dashboard-summary/scoped","GET",u=>u.searchParams.get("from")===date&&u.searchParams.get("to")===date),
      page.getByRole("button",{name:"Apply",exact:true}).click({timeout:120000})]);
  }
  const data=await json(res,"Scoped dashboard");
  check(data.from===date&&data.to===date&&Number.isFinite(data.locations)&&data.rows.length===Math.min(10,data.locations),
    "Scoped date or first-page mismatch");
  check(await page.getByRole("combobox",{name:"Select tenant scope"}).count()===0,"Unexpected restricted tenant selector");
  const ids=new Set();let ownFound=false;
  function checkPage(p){
    check(p.locations===data.locations&&p.punches===data.punches&&p.punchingStaff===data.punchingStaff,"Scoped totals changed across pages");
    for(const row of p.rows){
      check(row.location!==excluded&&Number(row.id)!==Number(other[0].id),"Forbidden source included in dashboard");
      check(!ids.has(row.id),"Overlapping database page");
      ids.add(row.id);if(own&&row.location===own&&row.punches>0)ownFound=true;
    }
  }
  checkPage(data);
  check(data.locations<=1000,"Smoke page cap exceeded");
  for(let p=1;p<Math.ceil(data.locations/10);p++)
    checkPage(await json(await request(rc,user,"dashboard-summary/scoped",{from:date,to:date,page:p,size:10}),"Scoped next page"));
  check(ids.size===data.locations,"Incomplete scoped page coverage");
  if(data.locations>0)await page.getByRole("heading",{name:"Location overview",exact:true}).waitFor({state:"visible",timeout:120000});
  else await page.getByText(/No verified RFID location is available/).waitFor({state:"visible",timeout:120000});
  if(own)check(ownFound,"Expected own verified populated location not found");
  else console.log("NOTICE positive populated own-location assertion not requested");
  console.log("PASS scoped dashboard page/count and forbidden location exclusion; locations",data.locations);
  // A caller cannot select another company/tenant via query parameters. The API resolves authenticated hierarchy.
  const forged=await json(await request(rc,user,"dashboard-summary/scoped",{from:date,to:date,page:0,size:10,
    tenantId:999999,companyId:other[0].companyId,branchId:other[0].branchId}),"Scoped override");
  check(forged.locations===data.locations&&forged.rows.map(r=>r.id).join()===data.rows.map(r=>r.id).join(),"Override changed scope");
  stage="Direct legacy dashboard denial";
  // All 23 active tenant-wide endpoint paths must reject the restricted account, including explicit location.
  for(const path of legacy){
    const response=await request(rc,user,path,{clientCode:code,date,start:date,end:date,from:date,to:date,location:excluded});
    check(response.status()===403,"Restricted legacy "+path+" HTTP "+response.status());
  }
  console.log("PASS all",legacy.length,"tenant-wide dashboard endpoints denied 403");
  await rc.close();
  console.log("PASS focused company/branch dashboard smoke; no mapping changes or other reports repeated.");
}
main().catch(err=>{
  console.error("FAIL at stage:",stage);
  console.error(err instanceof Failure?err.message:err?.name==="TimeoutError"?"Timed out at the stage above.":"Local browser or API error at the stage above.");
  process.exitCode=1;
}).finally(async()=>{if(browser)await browser.close();});
