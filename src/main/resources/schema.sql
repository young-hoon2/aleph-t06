CREATE TABLE IF NOT EXISTS pds_plans (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 title varchar(150) NOT NULL CHECK (length(trim(title)) > 0),
 start_date date NOT NULL, end_date date NOT NULL CHECK (end_date >= start_date),
 priority varchar(8) NOT NULL CHECK (priority IN ('HIGH','MEDIUM','LOW')),
 success_criteria varchar(1000) NOT NULL CHECK (length(trim(success_criteria)) > 0),
 estimated_minutes integer NOT NULL CHECK (estimated_minutes BETWEEN 1 AND 100000),
 carryover varchar(1000) NOT NULL DEFAULT '',
 version integer NOT NULL DEFAULT 1 CHECK (version > 0),
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS pds_plan_versions (
 plan_id bigint NOT NULL REFERENCES pds_plans(id), version integer NOT NULL CHECK (version > 0),
 title varchar(150) NOT NULL, start_date date NOT NULL, end_date date NOT NULL,
 priority varchar(8) NOT NULL, success_criteria varchar(1000) NOT NULL,
 estimated_minutes integer NOT NULL, carryover varchar(1000) NOT NULL,
 saved_at timestamptz NOT NULL DEFAULT now(), PRIMARY KEY(plan_id,version)
);
CREATE TABLE IF NOT EXISTS pds_tasks (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, plan_id bigint NOT NULL REFERENCES pds_plans(id),
 title varchar(150) NOT NULL CHECK (length(trim(title)) > 0),
 due_date date NOT NULL, priority varchar(8) NOT NULL CHECK (priority IN ('HIGH','MEDIUM','LOW')),
 tag varchar(100) NOT NULL, estimated_minutes integer NOT NULL CHECK (estimated_minutes BETWEEN 1 AND 100000),
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(), deleted_at timestamptz
);
CREATE TABLE IF NOT EXISTS pds_executions (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, task_id bigint NOT NULL REFERENCES pds_tasks(id),
 request_id uuid NOT NULL UNIQUE,
 started_at timestamptz NOT NULL, ended_at timestamptz NOT NULL CHECK (ended_at > started_at),
 actual_minutes integer NOT NULL CHECK (actual_minutes BETWEEN 1 AND 100000),
 blocker varchar(1000) NOT NULL DEFAULT '', created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS pds_completions (
 task_id bigint PRIMARY KEY REFERENCES pds_tasks(id), completed_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS pds_reviews (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, plan_id bigint NOT NULL UNIQUE REFERENCES pds_plans(id),
 improvement varchar(1000) NOT NULL CHECK (length(trim(improvement)) > 0),
 next_plan_id bigint UNIQUE REFERENCES pds_plans(id),
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 CHECK (next_plan_id IS NULL OR next_plan_id <> plan_id)
);
CREATE INDEX IF NOT EXISTS pds_tasks_plan_idx ON pds_tasks(plan_id, id);
CREATE INDEX IF NOT EXISTS pds_executions_task_idx ON pds_executions(task_id, id);
