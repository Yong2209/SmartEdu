// Run with node --test and jsdom 26. Uses the real page and event handlers with an in-memory API.
const { test } = require('node:test');
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { join } = require('node:path');
const { JSDOM } = require('jsdom');
const read = name => readFileSync(join(__dirname, '..', 'Fe', name), 'utf8');
const tick = () => new Promise(resolve => setImmediate(resolve));

async function page(t, settings={}) {
  const {window:w} = new JSDOM(read('user_edit.html'), {url:'https://example.test/',runScripts:'outside-only'});
  const doc=w.document, errors=[], calls=[];
  const get=id=>doc.getElementById(id);
  const click=id=>get(id).click();
  const find=selector=>doc.querySelector(selector);
  const pick=(code,section)=>find('#schCourseList [data-pick-course="'+code+'"]'+
    (section ? '[data-pick-section="'+section+'"]' : ':not([data-pick-section])'));
  Object.assign(w,{TextDecoder,DecompressionStream,Blob,Response});
  w.confirm=()=>true;
  w.addEventListener('error',e=>errors.push(e.message));
  t.after(()=>{ w.close(); assert.deepEqual(errors,[]); });
  const courses=['CS','M','P','D','BLOCK'].map((courseCode,i)=>({courseCode,id:i+1,courseName:'Name '+courseCode,credits:3}));
  const sections=courses.flatMap(c=>[1,2].map(n=>({
    id:c.id*10+n,courseId:c.id,sectionCode:c.courseCode+n,sectionStatus:'OPEN',currentEnrollment:0,maxCapacity:20,
    meetings:[{weekday:c.id+1,startPeriod:1,endPeriod:3,roomName:'Room '+c.id}]
  })));
  const api=async (path,opts={})=>{
    const body=JSON.parse(opts.body||'{}');
    calls.push({path,body});
    if(path.endsWith('/semesters'))return [{id:1,semesterStatus:'ACTIVE'}];
    if(path.endsWith('/courses'))return courses;
    if(path.endsWith('/sections'))return sections;
    if(path.endsWith('/prerequisites') && settings.unavailable)throw Error("offline");
    if(path.endsWith('/prerequisites'))return {eligibleCourses:[],ineligibleCourses:body.courseIds.includes(5)?[
      {courseId:5,courseName:'BLOCK',missingPrerequisites:[{courseCode:'REQ',courseName:'Required'}]}]:[]};
    if(path.endsWith('/plans'))return {planId:30};
    if(path.endsWith('/schedule-preferences')||path.endsWith('/credit-limits'))return {};
    if(path.endsWith('/generate'))return {options:[],totalCandidates:0};
    return [];
  };
  if(settings.saved) w.localStorage.setItem('smartedu_manual_schedule_courses',JSON.stringify(settings.saved));
  w.eval(read('schedule.js'));
  w.dispatchEvent(new w.CustomEvent('smartedu:student-ready',{detail:{requestApi:api}}));
  await tick();
  function manual(code,section,weekday=6,room='Manual',credits=3,name='Other '+code.trim().toUpperCase()){
    click('btnAddManualCourse');
    get('manualCourseCode').value=code;
    get('manualCourseName').value=name;
    get('manualCourseCredits').value=credits;
    for(const [field,value] of Object.entries({sectionCode:section,roomName:room,instructorName:'Teacher'})){
      find('[data-section-field="'+field+'"]').value=value;
    }
    find('[data-meeting-field="weekday"]').value=weekday;
    click('saveManualCourse');
  }
  async function csv(rows){
    const input=get('manualCoursesInput');
    const header='coursecode,coursename,credits,sectioncode,classname,weekday,startperiod,endperiod,instructor,room';
    Object.defineProperty(input,'files',{configurable:true,value:[{name:'test.csv',text:async()=>[header,...rows].join('\n')}]});
    input.dispatchEvent(new w.Event('change'));
    await tick();
  }
  const selected=()=>[...doc.querySelectorAll('[data-remove-section]')].map(el=>
    el.dataset.removeCourse+':'+el.dataset.removeSection).sort();
  return {w,doc,calls,find,get,pick,click,manual,selected,csv};
}

test('both tabs share sections, normalize duplicate keys, preserve metadata and remove synchronously',async t=>{
  const {pick,manual,click,selected,get,find,w}=await page(t);
  pick('CS').click();
  click('sourceManual');
  manual(' cs ',' cs1 ',6,'Wrong room',9);
  assert.deepEqual(selected(),['CS:CS1','CS:CS2']);
  manual('cs','L1');
  manual('CS',' l1 ',3,'Changed');
  manual('OTHER','L1');
  assert.equal(get('selCreditNum').textContent,'6');
  assert.equal(get('selCourseNum').textContent,'2');
  assert.deepEqual(selected(),['CS:CS1','CS:CS2','CS:L1','OTHER:L1']);
  const bank=JSON.parse(w.localStorage.getItem('smartedu_manual_schedule_courses'));
  assert.equal(bank[0].sections.length,1);
  assert.equal(bank[0].sections[0].roomName,'Manual');
  click('sourceCatalog');
  find('[data-remove-section="CS1"]').click();
  assert.equal(pick('CS').indeterminate,true);
  assert.equal(pick('CS','CS1').checked,false);
  assert.equal(pick('CS','CS2').checked,true);
  click('sourceManual');
  find('[data-remove-course="CS"]:not([data-remove-section])').click();
  assert.deepEqual(selected(),['OTHER:L1']);
  assert.equal(find('#manualCourseList [data-pick-course="CS"]').checked,false);
  click('sourceCatalog');
  assert.equal(pick('CS','CS2').checked,false);
  find('[data-remove-section="L1"]').click();
  assert.equal(get('selCourseNum').textContent,'0');
});

test('CSV merges existing and new sections, preserves multiple meetings and reselects removed sections',async t=>{
  const {csv,click,selected,w,find,pick}=await page(t);
  click('sourceManual');
  const first='CS,Name CS,3,L1,Class,2,1,3,T,Room';
  await csv([first,first,'CS,Name CS,3,L1,Class,3,1,3,T,Room']);
  click('sourceCatalog');
  pick('CS','CS2').click();
  click('sourceManual');
  await csv([first.replace('Room','Changed'),'CS,Name CS,3,L2,Class,4,1,3,T,Room']);
  assert.deepEqual(selected(),['CS:CS2','CS:L1','CS:L2']);
  const [c]=JSON.parse(w.localStorage.getItem('smartedu_manual_schedule_courses'));
  assert.equal(c.sections[0].meetings.length,2);
  assert.equal(c.sections[0].roomName,'Room');
  find('[data-remove-section="L1"]').click();
  await csv([first]);
  assert.equal(selected().length,3);
  find('[data-delete-manual]').click();
  assert.deepEqual(selected(),['CS:CS2']);
});

test('mixed schedule checks known prerequisites, credits, collision and saved snapshot',async t=>{
  const {calls,click,get,pick,manual,selected}=await page(t);
  pick('CS','CS1').click();
  pick('M','M1').click();
  pick('P','P1').click();
  click('sourceManual');
  manual('BLOCK','B1',7);
  manual('D','Dnew',2);
  manual('D','Dvalid',5);
  click('sourceCatalog');
  await tick();
  assert.match(get('creditPreview').textContent,/Required/);
  click('toStep2'); await tick();
  get('minCr').value=13;
  click('toStep3'); await tick();
  assert.match(get('scheduleStatusText').textContent,/không tìm thấy|khoảng tín chỉ/i);
  get('minCr').value=12;
  click('toStep3'); await tick();
  assert.match(get('optHeadSummary').textContent,/2 tổ hợp · 1 có xung đột .*1 hợp lệ/);
  assert.deepEqual(calls.filter(x=>x.path.endsWith('prerequisites')).at(-1).body.courseIds,[1,2,3,5,4]);
  click('btnSavePlan');click('confirmSaveTt');await tick();
  const snapshot=calls.find(x=>x.body.snapshot)?.body.snapshot;
  assert.equal(snapshot.option.totalCredits,12);
  assert.deepEqual(snapshot.option.sections.map(s=>s.sectionCode),['CS1','M1','P1','DVALID']);
  assert.equal(snapshot.weeklySchedule.meetings[0].roomName,'Room 1');
  click('backStep2');click('backStep1');
  assert.equal(selected().length,6);
});

test('catalog filter reaches backend even when continuing from manual tab',async t=>{
  const {calls,click,pick,get}=await page(t);
  for(const code of ['CS','M','P','D'])pick(code,code+'2').click();
  click('sourceManual');
  click('toStep2');await tick();click('toStep3');await tick();
  assert.deepEqual(calls.find(c=>c.path.endsWith('/generate'))?.body.selectedSectionIds,[12,22,32,42],get('scheduleStatusText').textContent);
});

test('the supplied Excel sample can be imported twice without multiplying classes or meetings',async t=>{
  const {w,get,click,selected}=await page(t);
  click('sourceManual');
  const input=get('manualCoursesInput');
  const file=readFileSync(join(__dirname,'../Fe/outputs/smartedu-schedule-sample/thoi-khoa-bieu-mau.xlsx'));
  Object.defineProperty(input,'files',{value:[{name:'sample.xlsx',arrayBuffer:async()=>file}]});
  for(let i=0;i<2;i++){
    input.dispatchEvent(new w.Event('change'));
    for(let wait=0;wait<100 && !get('toastTxt').textContent;wait++)await new Promise(resolve=>setTimeout(resolve,10));
    assert.equal(selected().length,7,get('toastTxt').textContent);
    assert.ok(selected().includes('DEMO-CS201:DEMO-CS201.01'));
    assert.ok(selected().includes('JAVA101:JAVA101.02'));
    assert.equal(get('selCourseNum').textContent,'4');
    assert.equal(get('selCreditNum').textContent,'12');
    get('toastTxt').textContent='';
  }
  click('sourceCatalog');
  click('toStep2');await tick();click('toStep3');await tick();
  assert.match(get('optHeadSummary').textContent,/8 tổ hợp · 4 có xung đột .*4 hợp lệ/);
});

test('manual code matching a catalog class uses official data and can be removed on either tab',async t=>{
  const {get,find,manual,click,pick,selected}=await page(t);
  click('sourceManual');
  manual('cs','cs1',4,'Wrong',12);
  click('sourceCatalog');
  assert.equal(get('selCreditNum').textContent,'3');
  assert.equal(pick('CS','CS1').checked,true);
  assert.equal(pick('CS','CS2').checked,false);
  assert.match(get('schSelList').textContent,/Name CS/);
  pick('CS','CS1').click();
  assert.deepEqual(selected(),[]);
  click('sourceManual');
  manual('CS','new');
  find('#manualCourseList [data-pick-section="NEW"]').click();
  assert.equal(get('selCreditNum').textContent,'0');
});

test('do not bypass prerequisites when the server cannot verify a known manual course',async t=>{
  const {get,click,manual}=await page(t,{unavailable:true});
  click('sourceManual');
  manual('BLOCK','A',2);
  manual('OUT','B',3,'Room',9);
  await tick();
  assert.match(get('creditPreview').textContent,/offline/);
  click('toStep2');await tick();click('toStep3');await tick();
  assert.match(get('scheduleStatusText').textContent,/offline/);
  assert.equal(get('optList').querySelectorAll('.opt-card').length,0);
});

test('mixed schedule still caps 27 valid options at 20 and rejects excess credits',async t=>{
  const {get,click,csv,pick,doc}=await page(t);
  pick('CS','CS1').click();
  click('sourceManual');
  const rows=['X','Y','Z'].flatMap((c,i)=>[1,2,3].map(n=>
    [c,c,3,n,'Class',i+3,1,3,'Teacher','Room'].join(',')));
  await csv(rows);
  click('toStep2');await tick();click('toStep3');await tick();
  assert.match(get('optHeadSummary').textContent,/27 hợp lệ · Hiển thị 20 phương án/);
  assert.equal(doc.querySelectorAll('#optList .opt-card').length,20);
  click('backStep2');click('backStep1');
  await csv(['Extra,Extra,15,1,Class,6,1,3,T,R']);
  assert.match(get('creditPreview').textContent,/Vượt 2/);
  click('toStep2');await tick();click('toStep3');await tick();
  assert.match(get('scheduleStatusText').textContent,/khoảng tín chỉ/);
});

test('editing a manual course adds a new section without restoring a deselected one',async t=>{
  const {click,manual,find,doc,pick,selected,get}=await page(t);
  click('sourceManual');
  manual('CS','Extra1');
  manual('CS','Extra2');
  find('[data-remove-section="EXTRA1"]').click();
  click('sourceCatalog');
  pick('CS','CS2').click();
  click('sourceManual');
  find('[data-edit-manual]').click();
  click('btnAddManualSection');
  const editor=doc.querySelectorAll('.manual-section-editor')[2];
  for(const [name,value] of Object.entries({sectionCode:'extra3',instructorName:'Teacher',roomName:'Room'})){
    editor.querySelector('[data-section-field="'+name+'"]').value=value;
  }
  click('saveManualCourse');
  assert.deepEqual(selected(),['CS:CS2','CS:EXTRA2','CS:EXTRA3']);
  assert.equal(get('selCreditNum').textContent,'3');
  for(let i=0;i<3;i++){click('sourceCatalog');click('sourceManual');}
  assert.deepEqual(selected(),['CS:CS2','CS:EXTRA2','CS:EXTRA3']);
});

test('choosing the first class leaves the catalog item and remaining classes visible',async t=>{
  const {pick,w,find}=await page(t);
  const list=()=>pick('CS','CS1').closest('.catalog-section-list');
  assert.equal(w.getComputedStyle(list()).display,'none');
  find('[data-toggle-course-sections="1"]').click();
  pick('CS','CS1').click();
  assert.notEqual(w.getComputedStyle(list()).display,'none');
  assert.notEqual(w.getComputedStyle(list().closest('.catalog-course-item')).display,'none');
  pick('CS','CS2').click();
  assert.equal(pick('CS').checked,true);
});

test('skip conflicting names without rejecting valid rows',async t=>{
  const {manual,selected,get,click,csv}=await page(t);
  manual('ABC','X',6,'Room',3,'  NAME   cs ');
  assert.deepEqual(selected(),[]);
  get('manualCourseName').value='Cơ sở dữ liệu';
  click('saveManualCourse');
  assert.deepEqual(selected(),['ABC:X']);
  await csv(['NEW,Math,3,M1,A,2,1,3,T,R','DB,CƠ   SỞ DỮ LIỆU,3,B,A,3,1,3,T,R'.normalize('NFD')]);
  assert.deepEqual(selected(),['ABC:X','NEW:M1']);
  await csv(['Q,Physics,3,M1,A,2,1,3,T,R','DIFF,physics,3,B,A,3,1,3,T,R']);
  assert.deepEqual(selected(),['ABC:X','NEW:M1','Q:M1']);
  assert.match(get('manualImportReport').textContent,/Dòng 3 .*mã Q/);
});

test('legacy duplicate is editable but cannot be selected',async t=>{
  const saved=[{localId:'old',courseCode:'OLD',courseName:'Name CS',credits:3,sections:[]}];
  const {get,find,click}=await page(t,{saved});
  click('sourceManual');
  assert.match(get('manualCourseList').textContent,/đã thuộc mã CS/);
  assert.ok(find('[data-edit-manual="old"]'));
  assert.equal(find('#manualCourseList [data-pick-course]'),null);
});

test('mixed file preserves valid rows and reports original line numbers even after blanks',async t=>{
  const {csv,selected,get}=await page(t);
  const ok='AA,Math,3,A1,A,2,1,3,T,R';
  await csv(['',ok,ok,'AA,Other,3,A2,B,3,4,6,T,R','BB,,3,B1,B,3,4,6,,R',
    'AA,Math,3,A1,A,2,2,4,T,R','BB,Science,3,B1,B,3,4,6,T,R']);
  assert.deepEqual(selected(),['AA:A1','BB:B1']);
  const report=get('manualImportReport');
  assert.equal(report.hidden,false);
  assert.match(report.textContent,/Đã nhập 2\/6 dòng/);
  const lines=[...report.querySelectorAll('li')].map(li=>li.textContent);
  assert.match(lines[0],/^Dòng 4 .*Trùng buổi/);
  assert.match(lines[1],/^Dòng 5 .*Trùng mã AA/);
  assert.match(lines[2],/^Dòng 6 .*Thiếu tên học phần, giảng viên/);
  assert.match(lines[3],/^Dòng 7 .*Trùng giờ/);
  await csv([ok,'CC,Music,3,C1,A,8,1,2,T,R']);
  assert.match(report.textContent,/Đã nhập 0\/2 dòng/);
  assert.deepEqual(selected(),['AA:A1','BB:B1']);
  await csv(['CC,Music,3,C1,A,4,1,2,T,R']);
  assert.equal(report.hidden,true);
});
