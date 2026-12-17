/* node mf-backend/test/backend.test.js  (needs: npm xlsx in NODE_PATH, python pyzipper, zip) */
const fs=require('fs'),vm=require('vm'),as=require('assert'),cp=require('child_process'),zlib=require('zlib'),crypto=require('crypto'),X=require('xlsx'),os=require('os'),path=require('path');
const tmp=fs.mkdtempSync(path.join(os.tmpdir(),'mf'));
const dbf=(rows,n)=>{const w=X.utils.book_new();X.utils.book_append_sheet(w,X.utils.aoa_to_sheet(rows),'s');fs.writeFileSync(tmp+'/'+n,X.write(w,{type:'buffer',bookType:'dbf'}))};
const A='Aditya Birla Sun Life Flexi Cap Fund - Growth',S='SBI Small Cap Fund - Regular Plan - Growth',H='HDFC ELSS Tax Saver Fund - Growth';let n=1;const T=[['AMC_CODE','FOLIO_NO','PRODCODE','SCHEME','INV_NAME','TRXNTYPE','TRXNNO','TRXNMODE','TRADDATE','PURPRICE','UNITS','AMOUNT','PAN','TRXN_NATUR']];
const add=(am,f,pc,s,nm,pan)=>{for(let m=1;m<=24;m++)T.push([am,f,pc,s,nm,'P',String(n++),'N',`${String((m-1)%12+1).padStart(2,'0')}/20/${2024+(m>12)}`,'100','10','1000',pan,`Systematic Investment (${m}/60)`])};
add('B','101','B1',A,'RAVI KUMAR','ABCPK1234F');add('L','303','L1',S,'RAVI KUMAR','ABCPK1234F');add('H','202','H1',H,'SITA DEVI','PQRPD9876Y');add('L','404','L1',S,'GOPAL RAO','LMNPR1111Z');
dbf(T,'wbr2.dbf');dbf([['FOLIOCHK','INV_NAME','PRODUCT','SCH_NAME','PAN_NO','MOBILE_NO','EMAIL','INV_DOB'],['101','RAVI KUMAR','B1',A,'ABCPK1234F','9876543210','ravi@x.com','12/25/1980'],['202','SITA DEVI','H1',H,'PQRPD9876Y','9876543211','sita@x.com','11/02/1985'],['404','GOPAL RAO','L1',S,'LMNPR1111Z','','gopal@x.com','']],'wbr9.dbf');
dbf([['PRODUCT','SCHEME','FOLIO_NO','INV_NAME','AUT_TRNTYP','AUTO_TRNO','AUTO_AMOUN','FROM_DATE','TO_DATE','CEASE_DATE','PERIODICIT','PERIOD_DAY','PAN'],['B1',A,'101','RAVI KUMAR','P','900','1000','01/20/2024','01/20/2030','','OM','20','ABCPK1234F']],'wbr49.dbf');
cp.execFileSync('python3',['-c',`import pyzipper,os
os.chdir(${JSON.stringify(tmp)})
for n,b in (('wbr2',256),('wbr9',128)):
  z=pyzipper.AESZipFile(n+'.zip','w',compression=pyzipper.ZIP_DEFLATED,encryption=pyzipper.WZ_AES);z.setencryption(pyzipper.WZ_AES,nbits=b);z.setpassword(b'Pass@123');z.write(n+'.dbf');z.close()`]);
cp.execFileSync('zip',['-q','-P','Pass@123','wbr49.zip','wbr49.dbf'],{cwd:tmp});
// Google services, small stand-ins
const i8=b=>Array.from(new Int8Array(b.buffer,b.byteOffset,b.length)),buf=a=>Buffer.from(Uint8Array.from(a,x=>x&255));
const blob=(d)=>{const b=typeof d==='string'?Buffer.from(d):buf(d);return{getBytes:()=>i8(b),getDataAsString:()=>b.toString('utf8')}};
const props={},cache={},sheets={},mails=[];let clock=Date.now();
const sheet=n=>{const g=sheets[n]=sheets[n]||[];return{getLastRow:()=>{let i=g.length;while(i&&g[i-1].every(v=>v===''))i--;return i},setFrozenRows(){},hideSheet(){},insertRowAfter(r){g.splice(r,0,[])},deleteRows(r,k){g.splice(r-1,k)},getRange(r,c,h,w=1){const o={getValues:()=>Array.from({length:h},(_,i)=>Array.from({length:w},(_,j)=>(g[r-1+i]||[])[c-1+j]??'')),setValues(v){as.equal(v.length,h);v.forEach((row,i)=>{as.equal(row.length,w);while(g.length<r+i)g.push([]);row.forEach((x,j)=>{as(String(x).length<=50000);g[r-1+i][c-1+j]=typeof x==='string'&&x[0]==="'"?x.slice(1):x})});return o},setRichTextValues(v){v.forEach((x,i)=>{while(g.length<r+i)g.push([]);g[r-1+i][c-1]=x[0]});return o},clearContent(){for(let i=0;i<h;i++)for(let j=0;j<w;j++)if(g[r-1+i])g[r-1+i][c-1+j]='';return o},setFontWeight:()=>o,setNumberFormat:()=>o};return o}}};
const book={getId:()=>'id',getSheetByName:n=>sheets[n]?sheet(n):null,insertSheet:n=>sheet(n)};const trig=[];
const msg=(id,rep,url)=>({id,internalDate:String(Date.now()),payload:{headers:[{name:'From',value:'CAMS Mailback Server <donotreply@camsonline.com>'},{name:'Subject',value:rep+'. x'}],body:{data:Buffer.from(url?`<td>${url}</td>`:'No Data').toString('base64url')}}});
const M=[msg('m4','WBR2'),msg('m3','WBR49','https://mailback3.camsonline.com/mailback_result/wbr49.zip'),msg('m2','WBR9','https://mailback3.camsonline.com/mailback_result/wbr9.zip'),msg('m1','WBR2','https://mailback28.camsonline.com/mailback_result/wbr2.zip')];
const NAV=`Scheme Code;ISIN;ISIN2;Scheme Name;Net Asset Value;Date\n1;INF1;-;${A};200;17-Dec-2026\n125494;INF2;-;SBI SMALL CAP FUND - Regular Plan - Growth;180;17-Dec-2026\n9;-;-;HDFC ELSS Tax Saver - Growth Plan;150;17-Dec-2026`;
const g={console,PropertiesService:{getScriptProperties:()=>({getProperty:k=>props[k]??null,setProperty:(k,v)=>{as(String(v).length<9000,k);props[k]=String(v)},deleteProperty:k=>{delete props[k]},getProperties:()=>({...props})})},CacheService:{getScriptCache:()=>({get:k=>cache[k]&&cache[k][1]>clock?cache[k][0]:null,put:(k,v,s)=>{as(s<=21600);cache[k]=[v,clock+s*1000]},remove:k=>{delete cache[k]}})},LockService:{getScriptLock:()=>({tryLock:()=>true,releaseLock(){}})},
SpreadsheetApp:{newRichTextValue:()=>{let u='';const o={setText:()=>o,setLinkUrl:x=>{u=x;return o},build:()=>u};return o},getActive:()=>book,openById:()=>book},ScriptApp:{getProjectTriggers:()=>trig,deleteTrigger(){},newTrigger:f=>{const o={};for(const k of['timeBased','everyDays','atHour','nearMinute','inTimezone'])o[k]=()=>o;o.create=()=>trig.push({getHandlerFunction:()=>f});return o}},MailApp:{getRemainingDailyQuota:()=>90,sendEmail:m=>mails.push(m)},ContentService:{MimeType:{JSON:1},createTextOutput:t=>({setMimeType:()=>JSON.parse(t)})},
Gmail:{Users:{Messages:{list:(u,o)=>/kfintech/.test(o.q)?{}:{messages:M.map(m=>({id:m.id}))},get:(u,id)=>M.find(m=>m.id===id)}}},UrlFetchApp:{fetch:u=>/amfi/.test(u)?{getContentText:()=>NAV}:{getResponseCode:()=>200,getContent:()=>i8(fs.readFileSync(tmp+'/'+u.split('/').pop()))}},
Utilities:{formatDate:(d,z,f)=>f==='yyyy-MM-dd'?'2026-12-18':'18 Dec',getUuid:()=>crypto.randomUUID(),computeDigest:(a,s)=>i8(crypto.createHash('sha256').update(s).digest()),base64EncodeWebSafe:b=>buf(b).toString('base64url'),base64Encode:b=>buf(b).toString('base64'),base64Decode:s=>i8(Buffer.from(s,'base64')),base64DecodeWebSafe:s=>i8(Buffer.from(s,'base64url')),newBlob:blob,gzip:b=>blob(i8(zlib.gzipSync(buf(b.getBytes())))),ungzip:b=>blob(i8(zlib.gunzipSync(buf(b.getBytes())))),DigestAlgorithm:{SHA_256:1},Charset:{UTF_8:1}}};
vm.createContext(g);vm.runInContext(fs.readFileSync(__dirname+'/../dist/Code.gs','utf8'),g);
const call=q=>g.doPost({postData:{contents:JSON.stringify(q)}}),code=()=>/(?:app is|code:) (\d{6})/.exec(mails[mails.length-1].body)[1];
g.setup();as.equal(trig.length,2);console.log(g.daily());props.CAMS_PW='nope';console.log(g.daily());as.equal(JSON.parse(props.DONE).length,1);props.CAMS_PW='Pass@123';console.log(g.daily());
const P=sheets.Clients;as.equal(P.length,4);console.log(P.map(r=>r.join(' | ')).join('\n'));const r=n=>P.find(x=>x[1]===n);as.equal(r('Ravi Kumar')[13],240*200+240*180);as.equal(r('Ravi Kumar')[10],'1980-12-25');
const again=g.daily();as(!/new trans/.test(again));
mails.length=0; // access rules
as.deepEqual(call({a:'otp',email:'nobody@x.com'}),{ok:1});as.equal(mails.length,0);as.equal(call({a:'home',ses:'zz'}).err,'LOCKED');as.equal(call({a:'constructor'}).err,'BAD');
call({a:'otp',email:'Ravi@X.com'});as.equal(mails[0].to,'ravi@x.com');as.equal(call({a:'login',email:'ravi@x.com',code:'000000',pin:'1234'}).err,'CODE');let L=call({a:'login',email:'ravi@x.com',code:code(),pin:'1234'});as(L.ok);
as.equal(call({a:'login',email:'ravi@x.com',code:code(),pin:'1234'}).err,'CODE_OLD');
let h=call({a:'home',ses:L.ses});as.equal(h.list.length,1);let v=h.list[0].view;as.equal(v.v,91200);as.equal(v.c,48000);as.equal(v.h.length,2);as.equal(v.h[0].code,'1');as.equal(v.h[1].code,'125494');as.equal(v.sips.length,1);as(v.x>30&&v.x<60,v.x);as(!JSON.stringify(h).includes('ABCPK1234F'));as.equal(v.gr.length,25);
// family and reference
r('Ravi Kumar')[5]='Kumar';r('Ravi Kumar')[6]='yes';r('Sita Devi')[5]='kumar ';r('Gopal Rao')[7]=r('Ravi Kumar')[0];
h=call({a:'home',ses:L.ses});as.deepEqual(Array.from(h.list,x=>[x.name,x.rel,x.ok,!!x.view]),[['Ravi Kumar','me',1,true],['Sita Devi','family',0,false],['Gopal Rao','ref',0,false]]);
const sita=r('Sita Devi')[0],gopal=r('Gopal Rao')[0];as.equal(call({a:'grant',ses:L.ses,cid:sita,code:'111111'}).err,'CODE_OLD');as(call({a:'ask',ses:L.ses,cid:sita}).ok);as.equal(mails.at(-1).to,'sita@x.com');as.equal(call({a:'grant',ses:L.ses,cid:gopal,code:code()}).err,'CODE_OLD');as(call({a:'grant',ses:L.ses,cid:sita,code:code()}).ok);
h=call({a:'home',ses:L.ses});as.equal(h.list[1].view.v,240*150);as(!h.list[2].view);
// Sita sees who can view and stops it; she cannot see Ravi
call({a:'otp',email:'sita@x.com'});const Q=call({a:'login',email:'sita@x.com',code:code(),pin:'4321'});let hs=call({a:'home',ses:Q.ses});as.equal(hs.list.length,1);as.equal(hs.seen.length,1);as.equal(call({a:'ask',ses:Q.ses,cid:r('Ravi Kumar')[0]}).err,'BAD');as.equal(call({a:'stop',ses:L.ses,cid:sita,k:hs.seen[0].k}).err,'BAD');call({a:'stop',ses:Q.ses,cid:sita,k:hs.seen[0].k});as(!call({a:'home',ses:L.ses}).list[1].view);
// owner's written permission
r('Sita Devi')[9]='yes';as(call({a:'home',ses:L.ses}).list[1].view);as.equal(call({a:'home',ses:Q.ses}).seen[0].by,'Ravi Kumar');
// PIN, fingerprint key, five wrong tries, access switched off
as(call({a:'open',tok:L.tok,pin:'1234'}).ses);as(call({a:'open',tok:L.tok,bio:L.bio}).ses);for(let i=0;i<4;i++)as.equal(call({a:'open',tok:L.tok,pin:'0000'}).err,'PIN');as.equal(call({a:'open',tok:L.tok,pin:'0000'}).err,'LOGIN');as.equal(call({a:'open',tok:L.tok,pin:'1234'}).err,'LOGIN');
r('Sita Devi')[8]='no';as.equal(call({a:'home',ses:Q.ses}).err,'LOGIN');as.equal(call({a:'open',tok:Q.tok,pin:'4321'}).err,'LOGIN');
clock+=1801e3;as.equal(call({a:'home',ses:L.ses}).err,'LOCKED');
for(let i=0;i<6;i++){const x=call({a:'otp',email:'gopal@x.com'});if(i>3)as.equal(x.err,'WAIT')}
// messages: nothing goes to clients until the owner types yes
const E=sheets.Settings,set=(k,v)=>E.find(x=>x[0]===k)[1]=v,to=()=>mails.map(m=>m.to+'|'+m.subject);as(mails.every(m=>/code|asks to see|MFS today/.test(m.subject)),to().join());
r('Ravi Kumar')[10]='1980-12-18';r('Sita Devi')[8]='yes';r('Gopal Rao')[12]='no';mails.length=0;delete props.LIST;g.daily();as.deepEqual(to(),['peacefultradingbymfs@gmail.com|MFS today: 2 client messages to send']);console.log(mails[0].body);as(/^https:\/\/wa\.me\/919876543210\?text=Dear%20Ravi/.test(sheets['WhatsApp today'][1][2]));
mails.length=0;set('Birthday and anniversary email','yes');set('Monthly statement email','yes');set('Monthly email day','18');set('SIP reminder email','yes');g.daily();console.log(to());as.equal(mails.length,4);const st=mails.find(m=>/statement/.test(m.subject)&&m.to==='ravi@x.com');as(/₹91,200/.test(st.body)&&/₹48,000/.test(st.htmlBody));fs.writeFileSync('/tmp/stmt.html',st.htmlBody);mails.length=0;g.daily();as.equal(mails.length,0);
call({a:'otp',email:'ravi@x.com'});const Z=call({a:'login',email:'ravi@x.com',code:code(),pin:'2222'});as.deepEqual(Array.from(call({a:'home',ses:Z.ses}).list[0].pop,x=>x.k),['birthday','sipdue']);r('Sita Devi')[8]='no';
g.daily();as.equal(r('Ravi Kumar')[6],'yes');as.equal(r('Sita Devi')[8],'no');console.log('all backend checks passed',Object.keys(props).length);
