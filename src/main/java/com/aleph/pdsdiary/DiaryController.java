package com.aleph.pdsdiary;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.*;
import java.util.*;

@RestController
@RequestMapping("/api")
public class DiaryController {
    private final JdbcTemplate db;
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    public DiaryController(JdbcTemplate db) { this.db = db; }
    public record PlanInput(@NotBlank @Size(max=150) String title, @NotNull LocalDate startDate,
        @NotNull LocalDate endDate, @NotBlank @Pattern(regexp="HIGH|MEDIUM|LOW") String priority,
        @NotBlank @Size(max=1000) String successCriteria, @NotNull @Min(1) @Max(100000) Integer estimatedMinutes,
        @Size(max=1000) String carryover) {}
    public record TaskInput(@NotBlank @Size(max=150) String title, @NotNull LocalDate dueDate,
        @NotBlank @Pattern(regexp="HIGH|MEDIUM|LOW") String priority, @NotBlank @Size(max=100) String tag,
        @NotNull @Min(1) @Max(100000) Integer estimatedMinutes) {}
    public record ExecutionInput(@NotNull UUID requestId, @NotNull LocalDateTime startedAt,
        @NotNull LocalDateTime endedAt, @NotNull @Min(1) @Max(100000) Integer actualMinutes,
        @Size(max=1000) String blocker) {}
    public record ReviewInput(@NotBlank @Size(max=1000) String improvement) {}
    private static String clean(String s) { return s == null ? "" : s.strip(); }
    private static ResponseStatusException bad(String msg) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,msg); }
    private static ResponseStatusException missing() { return new ResponseStatusException(HttpStatus.NOT_FOUND,"기록이 없습니다."); }
    private static ResponseStatusException conflict(String msg) { return new ResponseStatusException(HttpStatus.CONFLICT,msg); }
    private List<Map<String,Object>> rows(String sql,Object... args) {
        var result=db.queryForList(sql,args);
        for(var row:result) row.replaceAll((k,v)-> {
            if(v instanceof java.sql.Date d) return d.toLocalDate().toString();
            if(v instanceof java.sql.Timestamp t) return t.toInstant().toString();
            if(v instanceof OffsetDateTime t) return t.toInstant().toString();
            return v;
        });
        return result;
    }
    private Map<String,Object> one(String sql,Object... args) {
        var rows = rows(sql,args); if(rows.isEmpty()) throw missing(); return rows.getFirst();
    }
    private Map<String,Object> plan(long id) { return one("SELECT * FROM pds_plans WHERE id=?",id); }
    private Map<String,Object> lockPlan(long id) { return one("SELECT * FROM pds_plans WHERE id=? FOR UPDATE",id); }
    private Map<String,Object> lockTask(long id) { return one("SELECT * FROM pds_tasks WHERE id=? AND deleted_at IS NULL FOR UPDATE",id); }
    private void validatePlan(PlanInput p) { if(p.endDate().isBefore(p.startDate())) throw bad("종료일은 시작일 이후여야 합니다."); }
    private void snapshot(long id) {
        db.update("""
            INSERT INTO pds_plan_versions(plan_id,version,title,start_date,end_date,priority,success_criteria,estimated_minutes,carryover)
            SELECT id,version,title,start_date,end_date,priority,success_criteria,estimated_minutes,carryover FROM pds_plans WHERE id=?
            """,id);
    }
    private long insertPlan(PlanInput p,String carry) {
        validatePlan(p);
        long id = db.queryForObject("""
            INSERT INTO pds_plans(title,start_date,end_date,priority,success_criteria,estimated_minutes,carryover)
            VALUES(?,?,?,?,?,?,?) RETURNING id
            """,Long.class,clean(p.title()),p.startDate(),p.endDate(),p.priority(),clean(p.successCriteria()),p.estimatedMinutes(),carry);
        snapshot(id); return id;
    }
    @GetMapping("/plans") public List<Map<String,Object>> plans() {return rows("SELECT * FROM pds_plans ORDER BY start_date DESC,id DESC");}
    @PostMapping("/plans") @Transactional public Map<String,Object> create(@Valid @RequestBody PlanInput p) {return plan(insertPlan(p,clean(p.carryover())));}
    @PutMapping("/plans/{id}") @Transactional public Map<String,Object> edit(@PathVariable long id,@Valid @RequestBody PlanInput p) {
        validatePlan(p); lockPlan(id);
        db.update("UPDATE pds_plans SET title=?,start_date=?,end_date=?,priority=?,success_criteria=?,estimated_minutes=?,carryover=?,version=version+1,updated_at=now() WHERE id=?",
            clean(p.title()),p.startDate(),p.endDate(),p.priority(),clean(p.successCriteria()),p.estimatedMinutes(),clean(p.carryover()),id);
        snapshot(id); return plan(id);
    }
    @GetMapping("/plans/{id}/history") public List<Map<String,Object>> history(@PathVariable long id) {
        plan(id);return rows("SELECT * FROM pds_plan_versions WHERE plan_id=? ORDER BY version",id);
    }
    private static final String TASK_SELECT = "SELECT t.*, (c.task_id IS NOT NULL) AS completed,c.completed_at FROM pds_tasks t LEFT JOIN pds_completions c ON c.task_id=t.id ";
    private Map<String,Object> task(long id) {return one(TASK_SELECT+"WHERE t.id=?",id);}
    @GetMapping("/plans/{id}/tasks") public List<Map<String,Object>> tasks(@PathVariable long id,
        @RequestParam(defaultValue="") String q,@RequestParam(defaultValue="ALL") String status,
        @RequestParam(defaultValue="ALL") String priority,@RequestParam(defaultValue="") String tag,
        @RequestParam(defaultValue="due") String sort) {
        plan(id);
        if(!Set.of("ALL","OPEN","DONE","OVERDUE").contains(status) || !Set.of("ALL","HIGH","MEDIUM","LOW").contains(priority)) throw bad("잘못된 필터");
        String order = switch(sort) {case "due" -> "t.due_date ASC,t.id ASC";case "priority" -> "CASE t.priority WHEN 'HIGH' THEN 1 WHEN 'MEDIUM' THEN 2 ELSE 3 END,t.due_date ASC,t.id ASC";case "new" -> "t.id DESC";case "estimate" -> "t.estimated_minutes DESC,t.id ASC";default -> throw bad("잘못된 정렬");};
        StringBuilder sql=new StringBuilder(TASK_SELECT+"WHERE t.plan_id=? AND t.deleted_at IS NULL"); var params=new ArrayList<Object>();params.add(id);
        if(!q.isBlank()){sql.append(" AND (strpos(lower(t.title),lower(?))>0 OR strpos(lower(t.tag),lower(?))>0)");params.add(q);params.add(q);}
        if(!tag.isBlank()){sql.append(" AND t.tag=?");params.add(tag);}
        if(!priority.equals("ALL")){sql.append(" AND t.priority=?");params.add(priority);}
        if(status.equals("DONE"))sql.append(" AND c.task_id IS NOT NULL");
        if(status.equals("OPEN") || status.equals("OVERDUE"))sql.append(" AND c.task_id IS NULL");
        if(status.equals("OVERDUE")){sql.append(" AND t.due_date<?");params.add(LocalDate.now(SEOUL));}
        return rows(sql+" ORDER BY "+order,params.toArray());
    }
    @PostMapping("/plans/{id}/tasks") @Transactional public Map<String,Object> addTask(@PathVariable long id,@Valid @RequestBody TaskInput t) {
        plan(id);long taskId=db.queryForObject("INSERT INTO pds_tasks(plan_id,title,due_date,priority,tag,estimated_minutes) VALUES(?,?,?,?,?,?) RETURNING id",Long.class,id,clean(t.title()),t.dueDate(),t.priority(),clean(t.tag()),t.estimatedMinutes());return task(taskId);
    }
    @PutMapping("/tasks/{id}") @Transactional public Map<String,Object> editTask(@PathVariable long id,@Valid @RequestBody TaskInput t) {
        lockTask(id);db.update("UPDATE pds_tasks SET title=?,due_date=?,priority=?,tag=?,estimated_minutes=?,updated_at=now() WHERE id=?",clean(t.title()),t.dueDate(),t.priority(),clean(t.tag()),t.estimatedMinutes(),id);return task(id);
    }
    @DeleteMapping("/tasks/{id}") @Transactional public Map<String,Object> deleteTask(@PathVariable long id) {
        lockTask(id);db.update("UPDATE pds_tasks SET deleted_at=now(),updated_at=now() WHERE id=?",id);return Map.of("deleted",true);
    }
    @PostMapping("/tasks/{id}/complete") @Transactional public Map<String,Object> complete(@PathVariable long id) {
        lockTask(id);int n=db.update("INSERT INTO pds_completions(task_id) VALUES(?) ON CONFLICT(task_id) DO NOTHING",id);
        return Map.of("created",n==1,"task",task(id));
    }
    @PostMapping("/tasks/{id}/reopen") @Transactional public Map<String,Object> reopen(@PathVariable long id) {
        lockTask(id);db.update("DELETE FROM pds_completions WHERE task_id=?",id);return task(id);
    }
    @PostMapping("/tasks/{id}/executions") @Transactional public Map<String,Object> execute(@PathVariable long id,@Valid @RequestBody ExecutionInput e) {
        lockTask(id);if(!e.endedAt().isAfter(e.startedAt()))throw bad("종료 시각은 시작 이후여야 합니다.");
        if(e.actualMinutes()>Duration.between(e.startedAt(),e.endedAt()).toMinutes()) throw bad("실제 시간은 시작~종료 사이의 분 이하여야 합니다.");
        if(e.endedAt().atZone(SEOUL).toInstant().isAfter(Instant.now().plusSeconds(60)))throw bad("미래 실행 기록은 저장할 수 없습니다.");
        db.update("INSERT INTO pds_executions(task_id,request_id,started_at,ended_at,actual_minutes,blocker) VALUES(?,?,?,?,?,?) ON CONFLICT(request_id) DO NOTHING",id,e.requestId(),e.startedAt().atZone(SEOUL).toOffsetDateTime(),e.endedAt().atZone(SEOUL).toOffsetDateTime(),e.actualMinutes(),clean(e.blocker()));
        var row=one("SELECT * FROM pds_executions WHERE request_id=?",e.requestId());
        if(((Number)row.get("task_id")).longValue()!=id) throw conflict("다른 할 일의 요청 ID입니다.");return row;
    }
    @GetMapping("/plans/{id}/executions") public List<Map<String,Object>> executions(@PathVariable long id) {
        plan(id);return rows("SELECT e.*,t.title AS task_title FROM pds_executions e JOIN pds_tasks t ON t.id=e.task_id WHERE t.plan_id=? AND t.deleted_at IS NULL ORDER BY e.started_at DESC,e.id DESC",id);
    }
    @GetMapping("/plans/{id}/review") @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Map<String,Object> review(@PathVariable long id) {
        var p=plan(id);var records=rows(TASK_SELECT+"WHERE t.plan_id=? AND t.deleted_at IS NULL ORDER BY t.id",id);var logs=executions(id);
        var done=new ArrayList<Map<String,Object>>();var overdue=new ArrayList<Map<String,Object>>();var blocked=new ArrayList<Map<String,Object>>();
        Set<Long> blockedIds=new HashSet<>();long actual=0,estimated=0;for(var e:logs){actual+=((Number)e.get("actual_minutes")).longValue();if(!clean((String)e.get("blocker")).isEmpty())blockedIds.add(((Number)e.get("task_id")).longValue());}
        LocalDate today=LocalDate.now(SEOUL);
        for(var t:records){estimated+=((Number)t.get("estimated_minutes")).longValue();if(Boolean.TRUE.equals(t.get("completed")))done.add(t);else if(LocalDate.parse(t.get("due_date").toString()).isBefore(today))overdue.add(t);if(blockedIds.contains(((Number)t.get("id")).longValue()))blocked.add(t);}
        var saved=rows("SELECT * FROM pds_reviews WHERE plan_id=?",id);var out=new LinkedHashMap<String,Object>();
        out.put("plan",p);out.put("today",today.toString());out.put("metrics",Map.of("planned",records.size(),"completed",done.size(),"overdue",overdue.size(),"blocked",blocked.size(),"estimated_minutes",estimated,"actual_minutes",actual,"difference_minutes",actual-estimated));
        out.put("evidence",Map.of("planned",records,"completed",done,"overdue",overdue,"blocked",blocked,"estimated_minutes",records,"actual_minutes",logs,"difference_minutes",Map.of("tasks",records,"executions",logs)));out.put("saved_review",saved.isEmpty()?null:saved.getFirst());return out;
    }
    @PutMapping("/plans/{id}/review") @Transactional public Map<String,Object> saveReview(@PathVariable long id,@Valid @RequestBody ReviewInput r) {
        lockPlan(id);db.update("INSERT INTO pds_reviews(plan_id,improvement) VALUES(?,?) ON CONFLICT(plan_id) DO UPDATE SET improvement=excluded.improvement,updated_at=now() WHERE pds_reviews.next_plan_id IS NULL",id,clean(r.improvement()));
        var saved=one("SELECT * FROM pds_reviews WHERE plan_id=?",id);if(saved.get("next_plan_id")!=null && !Objects.equals(saved.get("improvement"),clean(r.improvement())))throw conflict("다음 계획에 반영된 회고는 보존됩니다.");return saved;
    }
    @PostMapping("/plans/{id}/next-plan") @Transactional public Map<String,Object> nextPlan(@PathVariable long id,@Valid @RequestBody PlanInput p) {
        var source=lockPlan(id);var r=one("SELECT * FROM pds_reviews WHERE plan_id=? FOR UPDATE",id);
        if(r.get("next_plan_id")!=null)return plan(((Number)r.get("next_plan_id")).longValue());
        if(!p.startDate().isAfter(LocalDate.parse(source.get("end_date").toString())))throw bad("다음 계획은 이전 계획 종료일보다 뒤에 시작해야 합니다.");
        long next=insertPlan(p,(String)r.get("improvement"));db.update("UPDATE pds_reviews SET next_plan_id=?,updated_at=now() WHERE plan_id=?",next,id);return plan(next);
    }
    @GetMapping("/export") @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Map<String,Object> export() {
        var out=new LinkedHashMap<String,Object>();out.put("schema_version",2);out.put("timezone","Asia/Seoul");out.put("duration_unit","minute");out.put("exported_at",Instant.now().toString());
        for(String table:List.of("pds_plans","pds_plan_versions","pds_tasks","pds_executions","pds_completions","pds_reviews"))out.put(table,rows("SELECT * FROM "+table+" ORDER BY "+(table.equals("pds_plan_versions")?"plan_id,version":table.equals("pds_completions")?"task_id":"id")));
        return out;
    }
}
