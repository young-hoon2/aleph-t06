"""Run ONLY against an isolated synthetic-data test database, not the T06 submission DB."""
import argparse, concurrent.futures, datetime as dt, json, urllib.request, urllib.error, uuid
p=argparse.ArgumentParser();p.add_argument('--isolated-test-db',action='store_true',required=True);p.add_argument('--port',type=int,default=8081);args=p.parse_args();base=f'http://localhost:{args.port}/api';n=0

def call(path, method='GET',data=None):
    b=None if data is None else json.dumps(data,ensure_ascii=False).encode()
    req=urllib.request.Request(base+path,data=b,method=method,headers={'Content-Type':'application/json'} if b is not None else {})
    with urllib.request.urlopen(req,timeout=60) as r:return json.load(r)

def check(name,condition):
    global n
    if not condition:raise AssertionError(name)
    n+=1;print(f'PASS {n:02d}: {name}',flush=True)

now=dt.datetime.now(dt.timezone(dt.timedelta(hours=9))).replace(tzinfo=None,second=0,microsecond=0);today=now.date();yesterday=today-dt.timedelta(days=1);tomorrow=today+dt.timedelta(days=1)
plan={'title':'합성 검사 '+str(uuid.uuid4())[:8],'startDate':str(yesterday),'endDate':str(tomorrow),'priority':'HIGH','successCriteria':'합성 검사 기준','estimatedMinutes':200,'carryover':''}
a=call('/plans','POST',plan);pid=a['id'];root=f'/plans/{pid}';check('plan fields',a['start_date']==str(yesterday) and a['priority']=='HIGH' and a['estimated_minutes']==200 and a['success_criteria']==plan['successCriteria'])
plan['title']+=' 수정';plan['estimatedMinutes']=210;b=call(root,'PUT',plan);h=call(root+'/history');check('original and changed versions preserve ID',b['id']==pid and len(h)==2 and h[0]['estimated_minutes']==200 and h[1]['estimated_minutes']==210)
ids=[]
for i in range(6):
    d={'title':f'합성 할 일 {i}','dueDate':str(yesterday if i in (0,1,2) else tomorrow),'priority':'HIGH' if i<2 else 'LOW','tag':'검사','estimatedMinutes':30+i};ids.append(call(root+'/tasks','POST',d)['id'])
check('six task rows',len(call(root+'/tasks'))==6)
x=call(f'/tasks/{ids[3]}','PUT',{'title':'<script>window.pdsXss=1</script>','dueDate':str(tomorrow),'priority':'MEDIUM','tag':'안전','estimatedMinutes':40});check('task edit, XSS literal round-trip (API only)',x['title']=='<script>window.pdsXss=1</script>' and x['estimated_minutes']==40)
check('search and filter',len(call(root+'/tasks?q=window&priority=MEDIUM'))==1 and len(call(root+'/tasks?tag=%EA%B2%80%EC%82%AC'))==5)
check('stable due + id sort',[x['id'] for x in call(root+'/tasks?sort=due')]==ids)
check('priority sort',[x['id'] for x in call(root+'/tasks?sort=priority')][:3]==[ids[0],ids[1],ids[3]])
call(f'/tasks/{ids[5]}','DELETE');check('soft deletion excluded',len(call(root+'/tasks'))==5)
with concurrent.futures.ThreadPoolExecutor(2) as pool:
    completed=list(pool.map(lambda _:call(f'/tasks/{ids[0]}/complete','POST'),range(2)))
check('two concurrent completion requests create one',sum(x['created'] for x in completed)==1 and call(root+'/review')['metrics']['completed']==1)
call(f'/tasks/{ids[0]}/reopen','POST');check('reopen decrements completed',call(root+'/review')['metrics']['completed']==0)
call(f'/tasks/{ids[0]}/complete','POST');check('complete again increments exactly once',call(root+'/review')['metrics']['completed']==1)
for i in range(3):
    data={'requestId':str(uuid.uuid4()),'startedAt':(now-dt.timedelta(minutes=60+i)).isoformat(),'endedAt':(now-dt.timedelta(minutes=i)).isoformat(),'actualMinutes':20+i,'blocker':'합성 막힘' if i<2 else ''};taskid=ids[1] if i<2 else ids[2];e=call(f'/tasks/{taskid}/executions','POST',data);e2=call(f'/tasks/{taskid}/executions','POST',data);check(f'execution {i+1} idempotent',e['id']==e2['id'] and e['actual_minutes']==20+i)
r=call(root+'/review');m=r['metrics'];check('all seven review calculations',m=={'planned':5,'completed':1,'overdue':2,'blocked':1,'estimated_minutes':167,'actual_minutes':63,'difference_minutes':-104});check('metric evidence links',len(r['evidence']['planned'])==5 and len(r['evidence']['actual_minutes'])==3 and len(r['evidence']['blocked'])==1)
check('execution does not overwrite original plan',call(root+'/history')==h)
call(root+'/review','PUT',{'improvement':'합성 다음 계획 개선점'});nplan=dict(plan,title='합성 다음 계획',startDate=str(tomorrow+dt.timedelta(days=1)),endDate=str(tomorrow+dt.timedelta(days=2)));nextp=call(root+'/next-plan','POST',nplan);check('review persists and links next plan',nextp['carryover']=='합성 다음 계획 개선점' and call(root+'/review')['saved_review']['next_plan_id']==nextp['id'])
exp=call('/export');check('export records and date rules',exp['schema_version']==2 and exp['timezone']=='Asia/Seoul' and sum(x['task_id']==ids[0] for x in exp['pds_completions'])==1 and any(x['id']==pid for x in exp['pds_plans']))
check('separate HTTP read matches IDs and values',call(root+'/review')['metrics']==m)
print(f'PASS {n}/{n}. Synthetic records remain in the isolated test database; never merge it into the submission database.')
