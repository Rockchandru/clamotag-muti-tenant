/** Isolated local read-only dynamic UI/role smoke. No private rows/credentials persisted. */
"use strict";
const { chromium } = require("playwright");
const env = process.env;
const base = new URL(env.CLAMOTAG_TEST_URL || "http://localhost:5173");
const clientCode = (env.CLAMOTAG_TEST_CLIENT_CODE || "").trim();
const timeout = 60000;
let stage = "preflight";
let browser;
class SmokeFailure extends Error {}
function ensure(condition, message) { if (!condition) throw new SmokeFailure(message); }
function isLocal(u) { return ["localhost", "127.0.0.1", "[::1]"].includes(u.hostname) && ["http:", "https:"].includes(u.protocol); }
function url(path) { return new URL(path, base).href; }
function waitApi(page, path, method = "GET", matches = () => true, wait = timeout) {
  return page.waitForResponse(r => {
    const u = new URL(r.url());
    return isLocal(u) && u.pathname.endsWith("/" + path) && r.request().method() === method && matches(u);
  }, { timeout: wait });
}
async function body(response, label) {
  ensure(response.ok(), label + " HTTP " + response.status());
  return response.json();
}

const mode=env.CLAMOTAG_DYNAMIC_UI_MODE||"All";
const date=env.CLAMOTAG_REPORT_DATE;
const wanted=env.CLAMOTAG_DIAGNOSTIC_LOCATION;
const baseApi=new URL("http://localhost:8888/api/");
const reportApi="report-dynamic-summary";
const restrictedRoles=new Set(["COMPANY_ADMIN","BRANCH_MANAGER","USER"]);
async function login(page,kind) {
  const master=kind==="Master", key=kind==="Master"?"MASTER":kind==="Tenant"?"TENANT":"RESTRICTED";
  await page.goto(url("/login"));
  await page.getByRole("tab",{name:master?"Master Admin":"Tenant Login",exact:true}).click();
  await page.locator("#login-email").fill(env["CLAMOTAG_"+key+"_USER"]);
  await page.locator("#login-password").fill(env["CLAMOTAG_"+key+"_PASSWORD"]);
  if(!master) await page.locator("#client-code").fill(clientCode);
  const [res]=await Promise.all([waitApi(page,"auth/login","POST"),page.getByRole("button",{name:"Sign In",exact:true}).click()]);
  const d=(await body(res,kind+" login"))?.data;
  ensure(d?.accessToken && (master?d.userType==="MASTERADMIN":kind==="Tenant"?d.userType==="SUPERADMIN":restrictedRoles.has(d.userType)),
    "Unexpected role: restricted test requires a genuine company/branch-limited account, not Super Admin.");
  if(!master) ensure(String(d.clientCode)===clientCode && Number(d.tenantId)>0,"Tenant login scope mismatch");
  if(kind!=="Restricted") {
    await page.waitForURL(u=>u.pathname==="/index",{timeout});
    await page.getByText(/^Welcome,/).first().waitFor({state:"visible",timeout});
  }
  console.log("PASS",kind,"login");
  return d;
}
async function api(context,d,path,params) {
  const u=new URL(path,baseApi);
  ensure(isLocal(u)&&u.origin===baseApi.origin,"Unexpected API origin");
  for(const [k,v] of Object.entries(params)) if(v!=null)u.searchParams.set(k,String(v));
  return context.request.get(u.href,{headers:{authorization:"Bearer "+d.accessToken,"x-client-code":clientCode,accept:"application/json"},maxRedirects:0,timeout:120000});
}
async function config(context,d,tenantId) {
  const p=await body(await api(context,d,"report-location-config/locations",{tenantId,q:wanted,size:100,page:0}),"Verified ownership");
  const matching=p.rows.filter(r=>r.location===wanted && r.status==="ACTIVE");
  ensure(p.total<=100 && matching.length===1,"Selected source not uniquely verified/active");
  return matching[0];
}
async function apply(page,tenantId,locationId,route,heading,employee,tower) {
  stage=heading+" UI filters";
  await page.goto(url("/rfid-report/"+route));
  await page.getByRole("heading",{name:heading,exact:true}).waitFor({state:"visible",timeout});
  const from=page.locator("#dynamic-staff-from"),to=page.locator("#dynamic-staff-to");
  await from.waitFor({state:"visible",timeout});
  await from.fill(date); await to.fill(date);
  const location=page.locator("#dynamic-staff-location");
  await location.selectOption({label:wanted},{timeout});
  const selected=Number(await location.inputValue());
  ensure(!locationId||Number(locationId)===selected,"Selected location identity mismatch");
  if(tower) await page.locator("#dynamic-staff-tower").selectOption(String(tower),{timeout});
  if(employee) await page.locator("#dynamic-staff-exact").fill(employee);
  ensure(await page.getByRole("combobox",{name:"Select tenant scope"}).count()===0,"Unexpected tenant selector inside report");
  const form=from.locator("xpath=ancestor::form[1]");
  const [res]=await Promise.all([
    waitApi(page,reportApi,"GET",()=>true,150000),form.locator('button[type="submit"]').click(),
  ]);
  const u=new URL(res.url());
  ensure(u.searchParams.get("tenantId")===String(tenantId)&&u.searchParams.get("locationId")===String(selected)&&
    u.searchParams.get("fromDate")===date&&u.searchParams.get("toDate")===date,"UI request scope/date mismatch");
  if(tower) ensure(u.searchParams.get("towerId")===String(tower),"Selected tower not sent");
  if(employee) ensure(u.searchParams.get("employeeId")===employee,"Exact employee not sent");
  const data=await body(res,heading);
  ensure(data.ready===true&&Number.isFinite(data.total)&&data.total>0&&data.rows.length===Math.min(25,data.total)
    &&data.rows.every(r=>Number(r.locationId)===selected),"Report unavailable, empty or incorrect page; verify scheduler completed");
  await page.locator("table tbody tr").first().waitFor({state:"visible",timeout});
  ensure(await page.locator("table tbody tr").count()===data.rows.length,"Rendered page row count mismatch");
  for(const t of data.rows[0].towers) await page.getByRole("columnheader",{name:t.label,exact:true}).waitFor({state:"visible",timeout});
  console.log("PASS",heading,"page",data.rows.length,"total",data.total,"dynamic towers",data.rows[0].towers.length);
  return {data,locationId:selected};
}
function parseCsv(bytes) {
  const csv=bytes.toString("utf8").replace(/^\uFEFF/,"");
  const records=[];let row=[],cell="",quoted=false;
  for(let i=0;i<csv.length;i++){
    const ch=csv[i];
    if(ch==='"'){
      if(quoted&&csv[i+1]==='"'){cell+='"';i++;}
      else quoted=!quoted;
    }else if(!quoted&&ch===","){row.push(cell);cell="";}
    else if(!quoted&&(ch==="\n"||ch==="\r")){
      if(ch==="\r"&&csv[i+1]==="\n")i++;
      row.push(cell);records.push(row);row=[];cell="";
    }else cell+=ch;
  }
  ensure(!quoted,"Unbalanced CSV");
  if(cell||row.length){row.push(cell);records.push(row);}
  return records;
}
async function verifyOneCsv(page,expected) {
  stage="Employee CSV format and button";
  const format=page.locator("#dynamic-staff-format");
  await format.selectOption("csv",{timeout:10000});
  const button=format.locator("xpath=parent::*").locator("button");
  ensure(await button.count()===1 && await format.inputValue()==="csv","CSV controls missing or ambiguous");
  ensure(await button.isEnabled(),"CSV export button disabled");
  const match=req=>{const u=new URL(req.url());return isLocal(u)&&u.pathname.endsWith("/"+reportApi+"/export")&&req.method()==="GET";};
  const issued=page.waitForRequest(match,{timeout:12000}).catch(()=>null);
  const file=page.waitForEvent("download",{timeout:150000}).catch(()=>null);
  await button.click({timeout:10000});
  stage="Employee CSV request";
  const req=await issued;
  ensure(req,"No local export GET after click");
  const params=new URL(req.url()).searchParams;
  ensure(params.get("format")==="csv" && params.get("employeeId")===expected.employeeId &&
    params.get("locationId")===String(expected.locationId) && params.get("fromDate")===date &&
    params.get("toDate")===date,"CSV request filters differ from Employee report");
  stage="Employee CSV response";
  const res=await req.response();
  ensure(res,"CSV request failed before HTTP response");
  console.log("Employee CSV HTTP",res.status());
  ensure(res.ok(),"CSV export HTTP "+res.status());
  stage="Employee CSV browser download";
  const download=await file;
  ensure(download,"HTTP success but no browser download. Check UI export error and active session.");
  try {
    ensure(download.suggestedFilename().endsWith(".csv"),"Expected a CSV download");
    stage="Employee CSV file read";
    const stream=await download.createReadStream();
    ensure(stream,"CSV download stream unavailable");
    const chunks=[];
    for await(const chunk of stream)chunks.push(chunk);
    stage="Employee CSV values";
    const records=parseCsv(Buffer.concat(chunks));
    ensure(records.length===2,"Single employee CSV row count mismatch");
    const header=records[0],row=records[1];
    for(const [name,value] of [["Actual",expected.total],["Expected",expected.expected],["Missing",expected.missing],["Raw",expected.rawCount],["Days",expected.employeeDays],
      ...expected.towers.map(t=>[t.label,t.count])]) {
      ensure(header.includes(name)&&value!==null&&row[header.indexOf(name)]===String(value),"CSV numeric/tower value parity mismatch");
    }
    console.log("PASS employee CSV UI download and exact numeric/tower value parity");
  } finally {await download.delete();}
}
async function main() {
  ensure(env.CLAMOTAG_ISOLATED_DB==="YES"&&isLocal(base)&&clientCode&&wanted&&/^\d{4}-\d{2}-\d{2}$/.test(date||"")
    &&["All","Master","Tenant","Restricted","Resume"].includes(mode),"Local preconditions missing");
  browser=await chromium.launch({headless:env.CLAMOTAG_HEADED!=="1"});
  let masterResult,verified,tenantId;
  if(mode!=="Tenant"&&mode!=="Resume"){
    const mc=await browser.newContext();
    const page=await mc.newPage();
    stage="Master login and selected tenant";
    const tenants=new Map();
    page.on("response",async r=>{
      try{
        if(isLocal(new URL(r.url()))&&new URL(r.url()).pathname.endsWith("/tenants")&&r.ok()){
          const list=(await r.json())?.data;
          if(Array.isArray(list))for(const item of list)if(item.clientCode&&(item.tenantId??item.id)!=null)
            tenants.set(String(item.clientCode),String(item.tenantId??item.id));
        }
      }catch{}
    });
    const master=await login(page,"Master");
    const select=page.getByRole("combobox",{name:"Select tenant scope"});
    await page.waitForFunction(()=>{const s=document.querySelector('select[aria-label="Select tenant scope"]');return s&&!s.disabled&&s.options.length>1;},undefined,{timeout});
    tenantId=tenants.get(clientCode);
    if(!tenantId)tenantId=await select.locator("option").evaluateAll((options,code)=>{
      const m=options.filter(o=>o.value&&o.textContent.trim().endsWith("("+code+")"));
      return m.length===1?m[0].value:null;
    },clientCode);
    ensure(tenantId,"Requested Master tenant scope unavailable");
    await select.selectOption(tenantId);
    stage="Master verified ownership";
    verified=await config(mc,master,tenantId);
    if(mode!=="Restricted"){
      masterResult=await apply(page,tenantId,verified.id,"summary","Summary Report");
      if(masterResult.data.total>25){
        stage="Master Summary next DB page";
        const [res]=await Promise.all([
          waitApi(page,reportApi,"GET",u=>u.searchParams.get("page")==="1",150000),
          page.getByRole("button",{name:"Next",exact:true}).last().click(),
        ]);
        const next=await body(res,"Summary next page");
        ensure(next.ready&&next.total===masterResult.data.total&&next.rows.length===Math.min(25,next.total-25)
          &&!next.rows.some(r=>masterResult.data.rows.some(x=>x.locationId===r.locationId&&x.employeeId===r.employeeId)),"Second DB page overlapped or changed");
        console.log("PASS Master Summary UI second database page");
      }
    }
    await mc.close();
  }
  if(mode==="All"||mode==="Tenant"||mode==="Resume"){
    const tc=await browser.newContext(),page=await tc.newPage();
    stage="Tenant login";
    const user=await login(page,"Tenant");
    if(tenantId)ensure(String(user.tenantId)===String(tenantId),"Tenant differs from Master selected scope");
    tenantId=user.tenantId;
    let summary;
    if(mode==="Resume"){
      stage="Tenant prepared employee selection";
      verified=await config(tc,user,tenantId);
      const data=await body(await api(tc,user,reportApi,{tenantId,locationId:verified.id,fromDate:date,toDate:date,page:0,size:1}),"Employee lookup");
      ensure(data.ready && data.rows.length===1 && data.rows[0].locationId===verified.id,"No prepared employee for this source/day");
      summary={data,locationId:verified.id};
    }else summary=await apply(page,tenantId,verified?.id,"summary","Summary Report");
    if(masterResult){
      ensure(summary.data.total===masterResult.data.total&&summary.data.rows.every(r=>
        masterResult.data.rows.some(x=>x.locationId===r.locationId&&x.employeeId===r.employeeId&&
          x.total===r.total&&x.expected===r.expected&&x.missing===r.missing&&x.rawCount===r.rawCount&&
          x.towers.length===r.towers.length&&r.towers.every(t=>x.towers.some(u=>u.towerId===t.towerId&&u.count===t.count)))),
        "Master/Tenant summary page/value parity differs; check refresh activity");
      console.log("PASS Master/Tenant first-page numeric/tower parity");
    }
    const example=summary.data.rows[0];
    const employee=await apply(page,tenantId,summary.locationId,"employee","Employee Report",example.employeeId);
    ensure(employee.data.total===1&&employee.data.rows[0].employeeId===example.employeeId&&employee.data.rows[0].total===example.total,
      "Employee report value/scope parity mismatch");
    await verifyOneCsv(page,employee.data.rows[0]);
    const tower=example.towers[0];
    const selected=await apply(page,tenantId,summary.locationId,"tower","Tower Report",example.employeeId,tower.towerId);
    ensure(selected.data.total===1&&selected.data.rows[0].towers.length===1&&selected.data.rows[0].total===tower.count,
      "Tower report count differs from Summary");
    console.log("PASS employee and tower values match summary data");
    await tc.close();
  }
  if(mode==="All"||mode==="Restricted"||mode==="Resume"){
    const rc=await browser.newContext(),page=await rc.newPage();
    stage="Same-client restricted login";
    const user=await login(page,"Restricted");
    ensure(String(user.tenantId)===String(tenantId)&&Number(user.companyId)>0,"Restricted account must belong to selected tenant and a company");
    const companyDiff=Number(user.companyId)!==Number(verified.companyId);
    const branchDiff=user.userType!=="COMPANY_ADMIN"&&Number(user.branchId)>0&&Number(user.branchId)!==Number(verified.branchId);
    ensure(companyDiff||branchDiff,"Account is not restricted away from the chosen verified source; select another company/branch login");
    stage="Restricted location options";
    const locs=await api(rc,user,"report-location-scope/locations",{tenantId,businessDate:date,activeOnly:false,page:0,size:100});
    if(locs.ok()){
      const list=await locs.json();
      ensure(list.total<=100&&!list.rows.some(r=>Number(r.id)===Number(verified.id)),"Forbidden source leaked in restricted location options");
      console.log("PASS same-client restricted location exclusion");
    }else{
      ensure(locs.status()===403,"Restricted options unexpected HTTP "+locs.status());
      console.log("NOTICE restricted account has no location/report view access; direct negative checks still run");
    }
    stage="Restricted direct summary and export denial";
    const params={tenantId,locationId:verified.id,fromDate:date,toDate:date,page:0,size:25};
    for(const path of [reportApi,reportApi+"/export"]){
      const denied=await api(rc,user,path,{...params,format:"csv"});
      ensure(denied.status()===403,"Forbidden same-client report/ export not denied: HTTP "+denied.status());
    }
    console.log("PASS same-client restricted direct report and export denial 403");
    if(!locs.ok())console.log("NOTICE module-denied account; company-scoped option behavior needs a restricted account with reports view permission.");
    await rc.close();
  }
  console.log("PASS focused dynamic UI verification mode",mode);
}
main().catch(err=>{
  console.error("FAIL at stage:",stage);
  console.error(err instanceof SmokeFailure?err.message:err?.name==="TimeoutError"?"Timed out at the stage above.":"Local browser or API error at the stage above.");
  process.exitCode=1;
}).finally(async()=>{if(browser)await browser.close();});
