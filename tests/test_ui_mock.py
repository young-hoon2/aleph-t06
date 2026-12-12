# Browser mock only. pip install playwright; requires installed Google Chrome.
from playwright.sync_api import sync_playwright,expect
from pathlib import Path
import json
root=Path(__file__).resolve().parents[1]/'src/main/resources/static'
p={'id':1,'title':'합성 계획','start_date':'2026-12-12','end_date':'2026-12-18','priority':'HIGH','success_criteria':'실제 자료는 입력하지 않음','estimated_minutes':60,'version':1,'carryover':''}
t={'id':5,'plan_id':1,'title':'<script>window.pdsXss=1</script>','due_date':'2026-12-18','priority':'MEDIUM','tag':'합성','estimated_minutes':30,'completed':False}
l={'id':1,'task_id':5,'task_title':t['title'],'started_at':'2026-12-12T00:00:00Z','ended_at':'2026-12-12T00:30:00Z','actual_minutes':25,'blocker':'합성 막힘'}
r={'plan':p,'today':'2026-12-12','metrics':{'planned':1,'completed':0,'overdue':0,'blocked':1,'estimated_minutes':30,'actual_minutes':25,'difference_minutes':-5},'evidence':{'planned':[t],'completed':[],'overdue':[],'blocked':[t],'estimated_minutes':[t],'actual_minutes':[l],'difference_minutes':{'tasks':[t],'executions':[l]}},'saved_review':None}
with sync_playwright() as pw:
 b=pw.chromium.launch(channel='chrome',args=['--no-sandbox']); page=b.new_page(viewport={'width':1280,'height':900});errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
 page.goto('about:blank');page.set_content((root/'index.html').read_text().replace('<link rel="stylesheet" href="style.css">','<style>'+ (root/'style.css').read_text()+'</style>').replace('<script defer src="app.js"></script>',''));page.evaluate("data => {window.fetch=async url=>({ok:true,json:async()=>data[url.split('?')[0]]||{}})}",{'/api/plans':[p],'/api/plans/1/history':[dict(p,saved_at='2026-12-12T00:00:00Z')],'/api/plans/1/tasks':[t],'/api/plans/1/executions':[l],'/api/plans/1/review':r,'/api/export':{'schema_version':2}});page.add_script_tag(content=(root/'app.js').read_text());expect(page.get_by_text('서버 연결됨')).to_be_visible();expect(page.locator('.task-title')).to_have_text(t['title']);assert page.evaluate('typeof window.pdsXss')=='undefined';print('PASS: literal malicious string and no execution (mock API)')
 page.get_by_text('최초 계획 및 수정 이력').click();expect(page.get_by_text('버전 1 · 최초 계획',exact=False)).to_be_visible();print('PASS: plan history visible')
 page.get_by_role('button',name='실행 추가',exact=True).click();expect(page.locator('[name=startedAt]')).to_have_value('');expect(page.locator('[name=actualMinutes]')).to_have_value('');page.get_by_role('button',name='취소',exact=True).click();print('PASS: real times not prefilled')
 page.get_by_role('button',name='03 회고').click();expect(page.locator('.metric')).to_have_count(7);page.get_by_role('button',name='차이 (실제−예상)',exact=False).click();expect(page.get_by_text('실제 시간의 근거')).to_be_visible();expect(page.get_by_text('실제 25분',exact=False)).to_be_visible();print('PASS: review metrics and evidence rendered')
 with page.expect_download() as d:page.get_by_role('button',name='전체 데이터 내보내기').click()
 assert json.loads(Path(d.value.path()).read_text())['schema_version']==2;print('PASS: JSON download')
 page.set_viewport_size({'width':375,'height':800});assert page.evaluate('document.documentElement.scrollWidth <= innerWidth');print('PASS: no mobile horizontal overflow')
 assert not errors,errors;print('PASS: no JS page exceptions');b.close()

