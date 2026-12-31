DROP TABLE IF EXISTS QRTZ_FIRED_TRIGGERS;
DROP TABLE IF EXISTS QRTZ_PAUSED_TRIGGER_GRPS;
DROP TABLE IF EXISTS QRTZ_SCHEDULER_STATE;
DROP TABLE IF EXISTS QRTZ_LOCKS;
DROP TABLE IF EXISTS QRTZ_SIMPLE_TRIGGERS;
DROP TABLE IF EXISTS QRTZ_SIMPROP_TRIGGERS;
DROP TABLE IF EXISTS QRTZ_CRON_TRIGGERS;
DROP TABLE IF EXISTS QRTZ_BLOB_TRIGGERS;
DROP TABLE IF EXISTS QRTZ_TRIGGERS;
DROP TABLE IF EXISTS QRTZ_JOB_DETAILS;
DROP TABLE IF EXISTS QRTZ_CALENDARS;

CREATE TABLE QRTZ_JOB_DETAILS (
  SCHED_NAME character varying(120) NOT NULL,
  JOB_NAME character varying(200) NOT NULL,
  JOB_GROUP character varying(200) NOT NULL,
  DESCRIPTION character varying(250) NULL,
  JOB_CLASS_NAME character varying(250) NOT NULL,
  IS_DURABLE boolean NOT NULL,
  IS_NONCONCURRENT boolean NOT NULL,
  IS_UPDATE_DATA boolean NOT NULL,
  REQUESTS_RECOVERY boolean NOT NULL,
  JOB_DATA bytea NULL
);

alter table QRTZ_JOB_DETAILS add primary key(SCHED_NAME,JOB_NAME,JOB_GROUP);

CREATE TABLE QRTZ_TRIGGERS (
  SCHED_NAME character varying(120) NOT NULL,
  TRIGGER_NAME character varying(200) NOT NULL,
  TRIGGER_GROUP character varying(200) NOT NULL,
  JOB_NAME character varying(200) NOT NULL,
  JOB_GROUP character varying(200) NOT NULL,
  DESCRIPTION character varying(250) NULL,
  NEXT_FIRE_TIME BIGINT NULL,
  PREV_FIRE_TIME BIGINT NULL,
  PRIORITY INTEGER NULL,
  TRIGGER_STATE character varying(16) NOT NULL,
  TRIGGER_TYPE character varying(8) NOT NULL,
  START_TIME BIGINT NOT NULL,
  END_TIME BIGINT NULL,
  CALENDAR_NAME character varying(200) NULL,
  MISFIRE_INSTR SMALLINT NULL,
  JOB_DATA bytea NULL
) ;

alter table QRTZ_TRIGGERS add primary key(SCHED_NAME,TRIGGER_NAME,TRIGGER_GROUP);

CREATE TABLE QRTZ_SIMPLE_TRIGGERS (
    SCHED_NAME character varying(120) NOT NULL,
    TRIGGER_NAME character varying(200) NOT NULL,
    TRIGGER_GROUP character varying(200) NOT NULL,
    REPEAT_COUNT BIGINT NOT NULL,
    REPEAT_INTERVAL BIGINT NOT NULL,
    TIMES_TRIGGERED BIGINT NOT NULL
) ;

alter table QRTZ_SIMPLE_TRIGGERS add primary key(SCHED_NAME,TRIGGER_NAME,TRIGGER_GROUP);

CREATE TABLE QRTZ_CRON_TRIGGERS (
    SCHED_NAME character varying(120) NOT NULL,
    TRIGGER_NAME character varying(200) NOT NULL,
    TRIGGER_GROUP character varying(200) NOT NULL,
    CRON_EXPRESSION character varying(120) NOT NULL,
    TIME_ZONE_ID character varying(80)
) ;

alter table QRTZ_CRON_TRIGGERS add primary key(SCHED_NAME,TRIGGER_NAME,TRIGGER_GROUP);

CREATE TABLE QRTZ_SIMPROP_TRIGGERS (
    SCHED_NAME character varying(120) NOT NULL,
    TRIGGER_NAME character varying(200) NOT NULL,
    TRIGGER_GROUP character varying(200) NOT NULL,
    STR_PROP_1 character varying(512) NULL,
    STR_PROP_2 character varying(512) NULL,
    STR_PROP_3 character varying(512) NULL,
    INT_PROP_1 INT NULL,
    INT_PROP_2 INT NULL,
    LONG_PROP_1 BIGINT NULL,
    LONG_PROP_2 BIGINT NULL,
    DEC_PROP_1 NUMERIC(13,4) NULL,
    DEC_PROP_2 NUMERIC(13,4) NULL,
    BOOL_PROP_1 boolean NULL,
    BOOL_PROP_2 boolean NULL
) ;

alter table QRTZ_SIMPROP_TRIGGERS add primary key(SCHED_NAME,TRIGGER_NAME,TRIGGER_GROUP);

CREATE TABLE QRTZ_BLOB_TRIGGERS (
    SCHED_NAME character varying(120) NOT NULL,
    TRIGGER_NAME character varying(200) NOT NULL,
    TRIGGER_GROUP character varying(200) NOT NULL,
    BLOB_DATA bytea NULL
) ;

alter table QRTZ_BLOB_TRIGGERS add primary key(SCHED_NAME,TRIGGER_NAME,TRIGGER_GROUP);

CREATE TABLE QRTZ_CALENDARS (
    SCHED_NAME character varying(120) NOT NULL,
    CALENDAR_NAME character varying(200) NOT NULL,
    CALENDAR bytea NOT NULL
) ;

alter table QRTZ_CALENDARS add primary key(SCHED_NAME,CALENDAR_NAME);

CREATE TABLE QRTZ_PAUSED_TRIGGER_GRPS (
    SCHED_NAME character varying(120) NOT NULL,
    TRIGGER_GROUP character varying(200) NOT NULL
) ;

alter table QRTZ_PAUSED_TRIGGER_GRPS add primary key(SCHED_NAME,TRIGGER_GROUP);

CREATE TABLE QRTZ_FIRED_TRIGGERS (
    SCHED_NAME character varying(120) NOT NULL,
    ENTRY_ID character varying(200) NOT NULL,
    TRIGGER_NAME character varying(200) NOT NULL,
    TRIGGER_GROUP character varying(200) NOT NULL,
    INSTANCE_NAME character varying(200) NOT NULL,
    FIRED_TIME BIGINT NOT NULL,
    SCHED_TIME BIGINT NOT NULL,
    PRIORITY INTEGER NOT NULL,
    STATE character varying(16) NOT NULL,
    JOB_NAME character varying(200) NULL,
    JOB_GROUP character varying(200) NULL,
    IS_NONCONCURRENT boolean NULL,
    REQUESTS_RECOVERY boolean NULL
) ;

alter table QRTZ_FIRED_TRIGGERS add primary key(SCHED_NAME,ENTRY_ID);

CREATE TABLE QRTZ_SCHEDULER_STATE (
    SCHED_NAME character varying(120) NOT NULL,
    INSTANCE_NAME character varying(200) NOT NULL,
    LAST_CHECKIN_TIME BIGINT NOT NULL,
    CHECKIN_INTERVAL BIGINT NOT NULL
) ;

alter table QRTZ_SCHEDULER_STATE add primary key(SCHED_NAME,INSTANCE_NAME);

CREATE TABLE QRTZ_LOCKS (
    SCHED_NAME character varying(120) NOT NULL,
    LOCK_NAME character varying(40) NOT NULL
) ;

alter table QRTZ_LOCKS add primary key(SCHED_NAME,LOCK_NAME);

CREATE INDEX IDX_QRTZ_J_REQ_RECOVERY ON QRTZ_JOB_DETAILS(SCHED_NAME,REQUESTS_RECOVERY);
CREATE INDEX IDX_QRTZ_J_GRP ON QRTZ_JOB_DETAILS(SCHED_NAME,JOB_GROUP);

CREATE INDEX IDX_QRTZ_T_J ON QRTZ_TRIGGERS(SCHED_NAME,JOB_NAME,JOB_GROUP);
CREATE INDEX IDX_QRTZ_T_JG ON QRTZ_TRIGGERS(SCHED_NAME,JOB_GROUP);
CREATE INDEX IDX_QRTZ_T_C ON QRTZ_TRIGGERS(SCHED_NAME,CALENDAR_NAME);
CREATE INDEX IDX_QRTZ_T_G ON QRTZ_TRIGGERS(SCHED_NAME,TRIGGER_GROUP);
CREATE INDEX IDX_QRTZ_T_STATE ON QRTZ_TRIGGERS(SCHED_NAME,TRIGGER_STATE);
CREATE INDEX IDX_QRTZ_T_N_STATE ON QRTZ_TRIGGERS(SCHED_NAME,TRIGGER_NAME,TRIGGER_GROUP,TRIGGER_STATE);
CREATE INDEX IDX_QRTZ_T_N_G_STATE ON QRTZ_TRIGGERS(SCHED_NAME,TRIGGER_GROUP,TRIGGER_STATE);
CREATE INDEX IDX_QRTZ_T_NEXT_FIRE_TIME ON QRTZ_TRIGGERS(SCHED_NAME,NEXT_FIRE_TIME);
CREATE INDEX IDX_QRTZ_T_NFT_ST ON QRTZ_TRIGGERS(SCHED_NAME,TRIGGER_STATE,NEXT_FIRE_TIME);
CREATE INDEX IDX_QRTZ_T_NFT_MISFIRE ON QRTZ_TRIGGERS(SCHED_NAME,MISFIRE_INSTR,NEXT_FIRE_TIME);
CREATE INDEX IDX_QRTZ_T_NFT_ST_MISFIRE ON QRTZ_TRIGGERS(SCHED_NAME,MISFIRE_INSTR,NEXT_FIRE_TIME,TRIGGER_STATE);
CREATE INDEX IDX_QRTZ_T_NFT_ST_MISFIRE_GRP ON QRTZ_TRIGGERS(SCHED_NAME,MISFIRE_INSTR,NEXT_FIRE_TIME,TRIGGER_GROUP,TRIGGER_STATE);

CREATE INDEX IDX_QRTZ_FT_TRIG_INST_NAME ON QRTZ_FIRED_TRIGGERS(SCHED_NAME,INSTANCE_NAME);
CREATE INDEX IDX_QRTZ_FT_INST_JOB_REQ_RCVRY ON QRTZ_FIRED_TRIGGERS(SCHED_NAME,INSTANCE_NAME,REQUESTS_RECOVERY);
CREATE INDEX IDX_QRTZ_FT_J_G ON QRTZ_FIRED_TRIGGERS(SCHED_NAME,JOB_NAME,JOB_GROUP);
CREATE INDEX IDX_QRTZ_FT_JG ON QRTZ_FIRED_TRIGGERS(SCHED_NAME,JOB_GROUP);
CREATE INDEX IDX_QRTZ_FT_T_G ON QRTZ_FIRED_TRIGGERS(SCHED_NAME,TRIGGER_NAME,TRIGGER_GROUP);
CREATE INDEX IDX_QRTZ_FT_TG ON QRTZ_FIRED_TRIGGERS(SCHED_NAME,TRIGGER_GROUP);


--
-- Table structure for table t_yak_ops_access_token
--

DROP TABLE IF EXISTS t_yak_ops_access_token;
CREATE TABLE t_yak_ops_access_token (
  id int NOT NULL  ,
  user_id int DEFAULT NULL ,
  token varchar(64) DEFAULT NULL ,
  expire_time timestamp DEFAULT NULL ,
  create_time timestamp DEFAULT NULL ,
  update_time timestamp DEFAULT NULL ,
  PRIMARY KEY (id)
) ;

--
-- Table structure for table t_yak_ops_alert
--

DROP TABLE IF EXISTS t_yak_ops_alert;
CREATE TABLE t_yak_ops_alert (
  id int NOT NULL  ,
  title varchar(512) DEFAULT NULL ,
  sign varchar(40) NOT NULL DEFAULT '',
  content text ,
  alert_status int DEFAULT '0' ,
  warning_type int DEFAULT '2' ,
  log text ,
  alertgroup_id int DEFAULT NULL ,
  create_time timestamp DEFAULT NULL ,
  update_time timestamp DEFAULT NULL ,
  project_code bigint DEFAULT NULL,
  workflow_definition_code bigint DEFAULT NULL,
  workflow_instance_id int DEFAULT NULL ,
  alert_type int DEFAULT NULL ,
  PRIMARY KEY (id)
);
comment on column t_yak_ops_alert.sign is 'sign=sha1(content)';

create index idx_status on t_yak_ops_alert (alert_status);
create index idx_sign on t_yak_ops_alert (sign);

--
-- Table structure for table t_yak_ops_alertgroup
--

DROP TABLE IF EXISTS t_yak_ops_alertgroup;
CREATE TABLE t_yak_ops_alertgroup(
  id             int NOT NULL,
  alert_instance_ids varchar (255) DEFAULT NULL,
  create_user_id int4         DEFAULT NULL,
  group_name     varchar(255) DEFAULT NULL,
  description    varchar(255) DEFAULT NULL,
  create_time    timestamp    DEFAULT NULL,
  update_time    timestamp    DEFAULT NULL,
  PRIMARY KEY (id),
  CONSTRAINT t_yak_ops_alertgroup_name_un UNIQUE (group_name)
) ;

--
-- Table structure for table t_yak_ops_command
--

DROP TABLE IF EXISTS t_yak_ops_command;
CREATE TABLE t_yak_ops_command (
  id int NOT NULL  ,
  command_type              int DEFAULT NULL ,
  workflow_definition_code   bigint NOT NULL ,
  command_param             text ,
  task_depend_type          int DEFAULT NULL ,
  failure_strategy          int DEFAULT '0' ,
  warning_type              int DEFAULT '0' ,
  warning_group_id          int DEFAULT NULL ,
  schedule_time             timestamp DEFAULT NULL ,
  start_time                timestamp DEFAULT NULL ,
  executor_id               int DEFAULT NULL ,
  update_time               timestamp DEFAULT NULL ,
  workflow_instance_priority int DEFAULT '2' ,
  worker_group              varchar(255),
  tenant_code               varchar(64) DEFAULT 'default',
  environment_code          bigint DEFAULT '-1',
  dry_run                   int DEFAULT '0' ,
  workflow_instance_id       int DEFAULT 0,
  workflow_definition_version int DEFAULT 0,
  PRIMARY KEY (id)
) ;

create index priority_id_index on t_yak_ops_command (workflow_instance_priority,id);

-- ----------------------------
-- Table structure for t_yak_ops_serial_command
-- ----------------------------
DROP TABLE IF EXISTS t_yak_ops_serial_command;
CREATE TABLE t_yak_ops_serial_command (
     id SERIAL PRIMARY KEY,
     workflow_definition_code BIGINT NOT NULL,
     workflow_definition_version INT NOT NULL,
     workflow_instance_id BIGINT NOT NULL,
     state SMALLINT NOT NULL DEFAULT 0,
     command TEXT,
     create_time TIMESTAMP NOT NULL DEFAULT now(),
     update_time TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX idx_workflow_instance_id ON t_yak_ops_serial_command (workflow_instance_id);
COMMENT ON TABLE t_yak_ops_serial_command IS 'serial command queue table';
COMMENT ON COLUMN t_yak_ops_serial_command.id IS 'primary key';
COMMENT ON COLUMN t_yak_ops_serial_command.workflow_definition_code IS 'workflow definition code';
COMMENT ON COLUMN t_yak_ops_serial_command.workflow_definition_version IS 'workflow definition version';
COMMENT ON COLUMN t_yak_ops_serial_command.workflow_instance_id IS 'workflow instance id';
COMMENT ON COLUMN t_yak_ops_serial_command.state IS 'state of the serial queue: 0 waiting, 1 fired';
COMMENT ON COLUMN t_yak_ops_serial_command.command IS 'command json';
COMMENT ON COLUMN t_yak_ops_serial_command.create_time IS 'create time';
COMMENT ON COLUMN t_yak_ops_serial_command.update_time IS 'update time';
-- ----------------------------
-- Table structure for t_yak_ops_serial_command
-- ----------------------------

--
-- Table structure for table t_yak_ops_datasource
--

DROP TABLE IF EXISTS t_yak_ops_datasource;
CREATE TABLE t_yak_ops_datasource (
  id int NOT NULL  ,
  name varchar(64) NOT NULL ,
  note varchar(255) DEFAULT NULL ,
  type int NOT NULL ,
  user_id int NOT NULL ,
  project_code bigint NOT NULL ,
  connection_params text NOT NULL ,
  create_time timestamp NOT NULL ,
  update_time timestamp DEFAULT NULL ,
  PRIMARY KEY (id),
  CONSTRAINT uk_datasource_project_name UNIQUE (project_code, name)
) ;

--
-- Table structure for table t_yak_ops_error_command
--

DROP TABLE IF EXISTS t_yak_ops_error_command;
CREATE TABLE t_yak_ops_error_command (
  id int NOT NULL  ,
  command_type              int DEFAULT NULL ,
  workflow_definition_code   bigint NOT NULL ,
  command_param             text ,
  task_depend_type          int DEFAULT NULL ,
  failure_strategy          int DEFAULT '0' ,
  warning_type              int DEFAULT '0' ,
  warning_group_id          int DEFAULT NULL ,
  schedule_time             timestamp DEFAULT NULL ,
  start_time                timestamp DEFAULT NULL ,
  executor_id               int DEFAULT NULL ,
  update_time               timestamp DEFAULT NULL ,
  workflow_instance_priority int DEFAULT '2' ,
  worker_group              varchar(255),
  tenant_code               varchar(64) DEFAULT 'default',
  environment_code          bigint DEFAULT '-1',
  dry_run                   int DEFAULT '0' ,
  message                   text ,
  workflow_instance_id       int DEFAULT 0,
  workflow_definition_version int DEFAULT 0,
  PRIMARY KEY (id)
);

--
-- Table structure for table t_yak_ops_workflow_definition
--

DROP TABLE IF EXISTS t_yak_ops_workflow_definition;
CREATE TABLE t_yak_ops_workflow_definition (
  id int NOT NULL  ,
  code bigint NOT NULL,
  name varchar(255) DEFAULT NULL ,
  version int NOT NULL DEFAULT 1,
  description text ,
  project_code bigint DEFAULT NULL ,
  release_state int DEFAULT NULL ,
  user_id int DEFAULT NULL ,
  global_params text ,
  locations text ,
  warning_group_id int DEFAULT NULL ,
  flag int DEFAULT NULL ,
  timeout int DEFAULT '0' ,
  execution_type int DEFAULT '0',
  create_time timestamp DEFAULT NULL ,
  update_time timestamp DEFAULT NULL ,
  PRIMARY KEY (id) ,
  CONSTRAINT workflow_definition_unique UNIQUE (name, project_code)
) ;

create unique index uniq_workflow_definition_code on t_yak_ops_workflow_definition (code);
create index workflow_definition_index_project_code on t_yak_ops_workflow_definition (project_code);

--
-- Table structure for table t_yak_ops_workflow_definition_log
--

DROP TABLE IF EXISTS t_yak_ops_workflow_definition_log;
CREATE TABLE t_yak_ops_workflow_definition_log (
  id int NOT NULL  ,
  code bigint NOT NULL,
  name varchar(255) DEFAULT NULL ,
  version int NOT NULL DEFAULT '1',
  description text ,
  project_code bigint DEFAULT NULL ,
  release_state int DEFAULT NULL ,
  user_id int DEFAULT NULL ,
  global_params text ,
  locations text ,
  warning_group_id int DEFAULT NULL ,
  flag int DEFAULT NULL ,
  timeout int DEFAULT '0' ,
  execution_type int DEFAULT '0',
  operator int DEFAULT NULL ,
  operate_time timestamp DEFAULT NULL ,
  create_time timestamp DEFAULT NULL ,
  update_time timestamp DEFAULT NULL ,
  PRIMARY KEY (id)
) ;

create UNIQUE index uniq_idx_code_version on t_yak_ops_workflow_definition_log (code,version);
create index workflow_definition_log_index_project_code on t_yak_ops_workflow_definition_log (project_code);

--
-- Table structure for table t_yak_ops_task_definition
--

DROP TABLE IF EXISTS t_yak_ops_task_definition;
CREATE TABLE t_yak_ops_task_definition (
  id int NOT NULL  ,
  code bigint NOT NULL,
  name varchar(255) DEFAULT NULL ,
  version int NOT NULL DEFAULT '1',
  description text ,
  project_code bigint DEFAULT NULL ,
  user_id int DEFAULT NULL ,
  task_type varchar(50) DEFAULT NULL ,
  task_execute_type int DEFAULT '0',
  task_params text ,
  flag int DEFAULT NULL ,
  task_priority int DEFAULT '2' ,
  worker_group varchar(255) DEFAULT NULL ,
  environment_code bigint DEFAULT '-1',
  fail_retry_times int DEFAULT NULL ,
  fail_retry_interval int DEFAULT NULL ,
  timeout_flag int DEFAULT NULL ,
  timeout_notify_strategy int DEFAULT NULL ,
  timeout int DEFAULT '0' ,
  delay_time int DEFAULT '0' ,
  task_group_id int DEFAULT NULL,
  task_group_priority int DEFAULT '0',
  resource_ids text ,
  cpu_quota int DEFAULT '-1' NOT NULL,
  memory_max int DEFAULT '-1' NOT NULL,
  create_time timestamp DEFAULT NULL ,
  update_time timestamp DEFAULT NULL ,
  PRIMARY KEY (id)
) ;

create index task_definition_index on t_yak_ops_task_definition (project_code,id);

--
-- Table structure for table t_yak_ops_task_definition_log
--

DROP TABLE IF EXISTS t_yak_ops_task_definition_log;
CREATE TABLE t_yak_ops_task_definition_log (
  id int NOT NULL  ,
  code bigint NOT NULL,
  name varchar(255) DEFAULT NULL ,
  version int NOT NULL DEFAULT '1',
  description text ,
  project_code bigint DEFAULT NULL ,
  user_id int DEFAULT NULL ,
  task_type varchar(50) DEFAULT NULL ,
  task_execute_type int DEFAULT '0',
  task_params text ,
  flag int DEFAULT NULL ,
  task_priority int DEFAULT '2' ,
  worker_group varchar(255) DEFAULT NULL ,
  environment_code bigint DEFAULT '-1',
  fail_retry_times int DEFAULT NULL ,
  fail_retry_interval int DEFAULT NULL ,
  timeout_flag int DEFAULT NULL ,
  timeout_notify_strategy int DEFAULT NULL ,
  timeout int DEFAULT '0' ,
  delay_time int DEFAULT '0' ,
  resource_ids text ,
  operator int DEFAULT NULL ,
  task_group_id int DEFAULT NULL,
  task_group_priority int DEFAULT '0',
  operate_time timestamp DEFAULT NULL ,
  cpu_quota int DEFAULT '-1' NOT NULL,
  memory_max int DEFAULT '-1' NOT NULL,
  create_time timestamp DEFAULT NULL ,
  update_time timestamp DEFAULT NULL ,
  PRIMARY KEY (id)
) ;

create index idx_task_definition_log_code_version on t_yak_ops_task_definition_log (code,version);
create index idx_task_definition_log_project_code on t_yak_ops_task_definition_log (project_code);

--
-- Table structure for table t_yak_ops_workflow_task_relation
--

DROP TABLE IF EXISTS t_yak_ops_workflow_task_relation;
CREATE TABLE t_yak_ops_workflow_task_relation (
  id int NOT NULL  ,
  name varchar(255) DEFAULT NULL ,
  project_code bigint DEFAULT NULL ,
  workflow_definition_code bigint DEFAULT NULL ,
  workflow_definition_version int DEFAULT NULL ,
  pre_task_code bigint DEFAULT NULL ,
  pre_task_version int DEFAULT '0' ,
  post_task_code bigint DEFAULT NULL ,
  post_task_version int DEFAULT '0' ,
  condition_type int DEFAULT NULL ,
  condition_params text ,
  create_time timestamp DEFAULT NULL ,
  update_time timestamp DEFAULT NULL ,
  PRIMARY KEY (id)
) ;

create index workflow_task_relation_idx_project_code_workflow_definition_code on t_yak_ops_workflow_task_relation (project_code,workflow_definition_code);
create index workflow_task_relation_idx_pre_task_code_version on t_yak_ops_workflow_task_relation (pre_task_code, pre_task_version);
create index workflow_task_relation_idx_post_task_code_version on t_yak_ops_workflow_task_relation (post_task_code, post_task_version);

--
-- Table structure for table t_yak_ops_workflow_task_relation_log
--

DROP TABLE IF EXISTS t_yak_ops_workflow_task_relation_log;
CREATE TABLE t_yak_ops_workflow_task_relation_log (
  id int NOT NULL  ,
  name varchar(255) DEFAULT NULL ,
  project_code bigint DEFAULT NULL ,
  workflow_definition_code bigint DEFAULT NULL ,
  workflow_definition_version int DEFAULT NULL ,
  pre_task_code bigint DEFAULT NULL ,
  pre_task_version int DEFAULT '0' ,
  post_task_code bigint DEFAULT NULL ,
  post_task_version int DEFAULT '0' ,
  condition_type int DEFAULT NULL ,
  condition_params text ,
  operator int DEFAULT NULL ,
  operate_time timestamp DEFAULT NULL ,
  create_time timestamp DEFAULT NULL ,
  update_time timestamp DEFAULT NULL ,
  PRIMARY KEY (id)
) ;

create index workflow_task_relation_log_idx_project_code_workflow_definition_code on t_yak_ops_workflow_task_relation_log (project_code,workflow_definition_code);

--
-- Table structure for table t_yak_ops_workflow_instance
--

DROP TABLE IF EXISTS t_yak_ops_workflow_instance;
CREATE TABLE t_yak_ops_workflow_instance (
  id int NOT NULL  ,
  name varchar(255) DEFAULT NULL ,
  workflow_definition_code bigint DEFAULT NULL ,
  workflow_definition_version int NOT NULL DEFAULT 1 ,
  project_code bigint DEFAULT NULL ,
  state int DEFAULT NULL ,
  state_history text,
  recovery int DEFAULT NULL ,
  start_time timestamp DEFAULT NULL ,
  end_time timestamp DEFAULT NULL ,
  run_times int DEFAULT NULL ,
  host varchar(135) DEFAULT NULL ,
  command_type int DEFAULT NULL ,
  command_param text ,
  task_depend_type int DEFAULT NULL ,
  max_try_times int DEFAULT '0' ,
  failure_strategy int DEFAULT '0' ,
  warning_type int DEFAULT '0' ,
  warning_group_id int DEFAULT NULL ,
  schedule_time timestamp DEFAULT NULL ,
  command_start_time timestamp DEFAULT NULL ,
  global_params text ,
  workflow_instance_json text ,
  flag int DEFAULT '1' ,
  update_time timestamp NULL ,
  is_sub_workflow int DEFAULT '0' ,
  executor_id int NOT NULL ,
  executor_name varchar(64) DEFAULT NULL,
  history_cmd text ,
  dependence_schedule_times text ,
  workflow_instance_priority int DEFAULT '2' ,
  worker_group varchar(255) ,
  environment_code bigint DEFAULT '-1',
  timeout int DEFAULT '0' ,
  tenant_code               varchar(64) DEFAULT 'default',
  var_pool text ,
  dry_run int DEFAULT '0' ,
  next_workflow_instance_id int DEFAULT '0',
  restart_time timestamp DEFAULT NULL ,
  PRIMARY KEY (id)
) ;

create index workflow_instance_index on t_yak_ops_workflow_instance (workflow_definition_code,id);
create index start_time_index on t_yak_ops_workflow_instance (start_time,end_time);
create index idx_project_start_time_state on t_yak_ops_workflow_instance (project_code, start_time, is_sub_workflow, state);

--
-- Table structure for table t_yak_ops_project
--

DROP TABLE IF EXISTS t_yak_ops_project;
CREATE TABLE t_yak_ops_project (
  id int NOT NULL  ,
  name varchar(255) DEFAULT NULL ,
  code bigint NOT NULL,
  description varchar(255) DEFAULT NULL ,
  user_id int DEFAULT NULL ,
  flag int DEFAULT '1' ,
  create_time timestamp DEFAULT CURRENT_TIMESTAMP ,
  update_time timestamp DEFAULT CURRENT_TIMESTAMP ,
  PRIMARY KEY (id)
) ;

create index user_id_index on t_yak_ops_project (user_id);
CREATE UNIQUE INDEX unique_name on t_yak_ops_project (name);
CREATE UNIQUE INDEX unique_code on t_yak_ops_project (code);

--
-- Table structure for table t_yak_ops_project_parameter
--

DROP TABLE IF EXISTS t_yak_ops_project_parameter;
CREATE TABLE t_yak_ops_project_parameter (
  id int NOT NULL  ,
  param_name varchar(255) NOT NULL ,
  param_value text NOT NULL ,
  param_data_type varchar(50) DEFAULT 'VARCHAR',
  code bigint NOT NULL,
  project_code bigint NOT NULL,
  user_id int DEFAULT NULL ,
  operator int DEFAULT NULL ,
  create_time timestamp DEFAULT CURRENT_TIMESTAMP ,
  update_time timestamp DEFAULT CURRENT_TIMESTAMP ,
  PRIMARY KEY (id)
) ;

CREATE UNIQUE INDEX unique_project_parameter_name on t_yak_ops_project_parameter (project_code, param_name);
CREATE UNIQUE INDEX unique_project_parameter_code on t_yak_ops_project_parameter (code);


--
-- Table structure for table t_yak_ops_project_preference
--
DROP TABLE IF EXISTS t_yak_ops_project_preference;
CREATE TABLE t_yak_ops_project_preference
(
    id int NOT NULL  ,
    code bigint NOT NULL,
    project_code bigint NOT NULL,
    preferences varchar(512) NOT NULL,
    user_id int DEFAULT NULL ,
    state int default 1,
    create_time timestamp DEFAULT CURRENT_TIMESTAMP ,
    update_time timestamp DEFAULT CURRENT_TIMESTAMP ,
    PRIMARY KEY (id)
);

CREATE UNIQUE INDEX unique_project_preference_project_code on t_yak_ops_project_preference (project_code);
CREATE UNIQUE INDEX unique_project_preference_code on t_yak_ops_project_preference (code);


--
-- Table structure for table t_yak_ops_queue
--

DROP TABLE IF EXISTS t_yak_ops_queue;
CREATE TABLE t_yak_ops_queue (
  id int NOT NULL  ,
  queue_name varchar(64) DEFAULT NULL ,
  queue varchar(64) DEFAULT NULL ,
  create_time timestamp DEFAULT NULL ,
  update_time timestamp DEFAULT NULL ,
  PRIMARY KEY (id)
);
-- add unique key to t_yak_ops_queue
CREATE UNIQUE INDEX unique_queue_name on t_yak_ops_queue (queue_name);

--
-- Table structure for table t_yak_ops_relation_datasource_user
--

DROP TABLE IF EXISTS t_yak_ops_relation_datasource_user;
CREATE TABLE t_yak_ops_relation_datasource_user (
  id int NOT NULL  ,
  user_id int NOT NULL ,
  datasource_id int DEFAULT NULL ,
  perm int DEFAULT '1' ,
  create_time timestamp DEFAULT NULL ,
  update_time timestamp DEFAULT NULL ,
  PRIMARY KEY (id)
) ;

--
-- Table structure for table t_yak_ops_relation_workflow_instance
--

DROP TABLE IF EXISTS t_yak_ops_relation_workflow_instance;
CREATE TABLE t_yak_ops_relation_workflow_instance (
  id int NOT NULL  ,
  parent_workflow_instance_id int DEFAULT NULL ,
  parent_task_instance_id int DEFAULT NULL ,
  workflow_instance_id int DEFAULT NULL ,
  PRIMARY KEY (id)
) ;
create index idx_relation_workflow_instance_parent_workflow_task on t_yak_ops_relation_workflow_instance (parent_workflow_instance_id, parent_task_instance_id);
create index idx_relation_workflow_instance_workflow_instance_id on t_yak_ops_relation_workflow_instance (workflow_instance_id);


--
-- Table structure for table t_yak_ops_relation_project_user
--

DROP TABLE IF EXISTS t_yak_ops_relation_project_user;
CREATE TABLE t_yak_ops_relation_project_user (
  id int NOT NULL  ,
  user_id int NOT NULL ,
  project_id int DEFAULT NULL ,
  perm int DEFAULT '1' ,
  create_time timestamp DEFAULT NULL ,
  update_time timestamp DEFAULT NULL ,
  PRIMARY KEY (id),
  CONSTRAINT t_yak_ops_relation_project_user_un UNIQUE (user_id, project_id)
) ;
create index relation_project_user_id_index on t_yak_ops_relation_project_user (user_id);

--
-- Table structure for table t_yak_ops_relation_resources_user
--
-- Deprecated
DROP TABLE IF EXISTS t_yak_ops_relation_resources_user;
CREATE TABLE t_yak_ops_relation_resources_user (
  id int NOT NULL ,
  user_id int NOT NULL ,
  resources_id int DEFAULT NULL ,
  perm int DEFAULT '1' ,
  create_time timestamp DEFAULT NULL ,
  update_time timestamp DEFAULT NULL ,
  PRIMARY KEY (id)
) ;

--
-- Table structure for table t_yak_ops_relation_udfs_user
--

DROP TABLE IF EXISTS t_yak_ops_relation_udfs_user;
CREATE TABLE t_yak_ops_relation_udfs_user (
  id int NOT NULL  ,
  user_id int NOT NULL ,
  udf_id int DEFAULT NULL ,
  perm int DEFAULT '1' ,
  create_time timestamp DEFAULT NULL ,
  update_time timestamp DEFAULT NULL ,
  PRIMARY KEY (id)
) ;
;

--
-- Table structure for table t_yak_ops_resources
--
-- Deprecated
DROP TABLE IF EXISTS t_yak_ops_resources;
CREATE TABLE t_yak_ops_resources (
  id int NOT NULL  ,
  alias varchar(64) DEFAULT NULL ,
  file_name varchar(64) DEFAULT NULL ,
  description varchar(255) DEFAULT NULL ,
  user_id int DEFAULT NULL ,
  type int DEFAULT NULL ,
  size bigint DEFAULT NULL ,
  create_time timestamp DEFAULT NULL ,
  update_time timestamp DEFAULT NULL ,
  pid int,
  full_name varchar(128),
  is_directory boolean DEFAULT FALSE,
  PRIMARY KEY (id),
  CONSTRAINT t_yak_ops_resources_un UNIQUE (full_name, type)
) ;

--
-- Table structure for table t_yak_ops_schedules
--

DROP TABLE IF EXISTS t_yak_ops_schedules;
CREATE TABLE t_yak_ops_schedules (
  id int NOT NULL ,
  workflow_definition_code bigint NOT NULL ,
  start_time timestamp NOT NULL ,
  end_time timestamp NOT NULL ,
  timezone_id varchar(40) default NULL ,
  crontab varchar(255) NOT NULL ,
  missed_fire_policy smallint NOT NULL DEFAULT 2,
  failure_strategy int NOT NULL ,
  user_id int NOT NULL ,
  release_state int NOT NULL ,
  warning_type int NOT NULL ,
  warning_group_id int DEFAULT NULL ,
  workflow_instance_priority int DEFAULT '2' ,
  worker_group varchar(255),
  tenant_code               varchar(64) DEFAULT 'default',
  environment_code bigint DEFAULT '-1',
  create_time timestamp NOT NULL ,
  update_time timestamp NOT NULL ,
  PRIMARY KEY (id)
);
CREATE UNIQUE INDEX uniq_schedules_workflow_definition_code ON t_yak_ops_schedules (workflow_definition_code);

--
-- Table structure for table t_yak_ops_session
--

DROP TABLE IF EXISTS t_yak_ops_session;
CREATE TABLE t_yak_ops_session (
  id varchar(64) NOT NULL ,
  user_id int DEFAULT NULL ,
  ip varchar(45) DEFAULT NULL ,
  last_login_time timestamp DEFAULT NULL ,
  PRIMARY KEY (id)
);

--
-- Table structure for table t_yak_ops_task_instance
--

DROP TABLE IF EXISTS t_yak_ops_task_instance;
CREATE TABLE t_yak_ops_task_instance (
  id int NOT NULL  ,
  name varchar(255) DEFAULT NULL ,
  task_type varchar(50) DEFAULT NULL ,
  task_execute_type int DEFAULT '0',
  task_code bigint NOT NULL,
  task_definition_version int NOT NULL DEFAULT '1' ,
  workflow_instance_id int DEFAULT NULL ,
  workflow_instance_name varchar(255) DEFAULT NULL,
  project_code bigint DEFAULT NULL,
  state int DEFAULT NULL ,
  submit_time timestamp DEFAULT NULL ,
  start_time timestamp DEFAULT NULL ,
  end_time timestamp DEFAULT NULL ,
  host varchar(135) DEFAULT NULL ,
  execute_path varchar(200) DEFAULT NULL ,
  log_path text DEFAULT NULL ,
  alert_flag int DEFAULT NULL ,
  retry_times int DEFAULT '0' ,
  pid int DEFAULT NULL ,
  app_link text ,
  task_params text ,
  flag int DEFAULT '1' ,
  retry_interval int DEFAULT NULL ,
  max_retry_times int DEFAULT NULL ,
  task_instance_priority int DEFAULT NULL ,
  worker_group varchar(255),
  environment_code bigint DEFAULT '-1',
  environment_config text,
  executor_id int DEFAULT NULL ,
  executor_name varchar(64) DEFAULT NULL ,
  first_submit_time timestamp DEFAULT NULL ,
  delay_time int DEFAULT '0' ,
  task_group_id int DEFAULT NULL,
  var_pool text ,
  dry_run int DEFAULT '0' ,
  cpu_quota int DEFAULT '-1' NOT NULL,
  memory_max int DEFAULT '-1' NOT NULL,
  PRIMARY KEY (id)
) ;

create index idx_task_instance_code_version on t_yak_ops_task_instance (task_code, task_definition_version);
create index idx_project_submit_time_state on t_yak_ops_task_instance (project_code, submit_time, state);
create index idx_data_sync_latest_task on t_yak_ops_task_instance (project_code, task_type, flag, task_code, id);

--
-- Table structure for t_yak_ops_task_instance_context
--
DROP TABLE IF EXISTS t_yak_ops_task_instance_context;
CREATE TABLE t_yak_ops_task_instance_context (
  id SERIAL NOT NULL,
  task_instance_id int NOT NULL,
  context text NOT NULL,
  context_type varchar(200) NOT NULL,
  create_time timestamp NOT NULL,
  update_time timestamp NOT NULL,
  PRIMARY KEY (id)
);

create unique index idx_task_instance_id on t_yak_ops_task_instance_context (task_instance_id, context_type);

--
-- Table structure for table t_yak_ops_tenant
--

DROP TABLE IF EXISTS t_yak_ops_tenant;
CREATE TABLE t_yak_ops_tenant (
  id int NOT NULL  ,
  tenant_code varchar(64) DEFAULT NULL ,
  description varchar(255) DEFAULT NULL ,
  queue_id int DEFAULT NULL ,
  create_time timestamp DEFAULT NULL ,
  update_time timestamp DEFAULT NULL ,
  PRIMARY KEY (id)
) ;
-- add unique key to t_yak_ops_tenant
CREATE UNIQUE INDEX unique_tenant_code on t_yak_ops_tenant (tenant_code);

--
-- Table structure for table t_yak_ops_udfs
--

DROP TABLE IF EXISTS t_yak_ops_udfs;
CREATE TABLE t_yak_ops_udfs (
  id int NOT NULL  ,
  user_id int NOT NULL ,
  func_name varchar(255) NOT NULL ,
  class_name varchar(255) NOT NULL ,
  type int NOT NULL ,
  arg_types varchar(255) DEFAULT NULL ,
  database varchar(255) DEFAULT NULL ,
  description varchar(255) DEFAULT NULL ,
  resource_id int NOT NULL ,
  resource_name varchar(255) NOT NULL ,
  create_time timestamp NOT NULL ,
  update_time timestamp NOT NULL ,
  PRIMARY KEY (id)
) ;
-- add unique key to t_yak_ops_udfs
CREATE UNIQUE INDEX unique_func_name on t_yak_ops_udfs (func_name);

--
-- Table structure for table t_yak_ops_user
--

DROP TABLE IF EXISTS t_yak_ops_user;
CREATE TABLE t_yak_ops_user (
  id int NOT NULL  ,
  user_name varchar(64) DEFAULT NULL ,
  user_password varchar(64) DEFAULT NULL ,
  user_type int DEFAULT NULL ,
  email varchar(64) DEFAULT NULL ,
  phone varchar(11) DEFAULT NULL ,
  tenant_id int DEFAULT -1 ,
  create_time timestamp DEFAULT NULL ,
  update_time timestamp DEFAULT NULL ,
  queue varchar(64) DEFAULT NULL ,
  state int DEFAULT 1 ,
  time_zone varchar(32) DEFAULT NULL,
  PRIMARY KEY (id)
);
comment on column t_yak_ops_user.state is 'state 0:disable 1:enable';

--
-- Table structure for table t_yak_ops_version
--

DROP TABLE IF EXISTS t_yak_ops_version;
CREATE TABLE t_yak_ops_version (
  id int NOT NULL ,
  version varchar(63) NOT NULL,
  PRIMARY KEY (id)
) ;
create unique index version_unique on t_yak_ops_version(version);

--
-- Table structure for table t_yak_ops_worker_group
--

DROP TABLE IF EXISTS t_yak_ops_worker_group;
CREATE TABLE t_yak_ops_worker_group (
  id bigint NOT NULL  ,
  name varchar(255) NOT NULL ,
  addr_list text DEFAULT NULL ,
  create_time timestamp DEFAULT NULL ,
  update_time timestamp DEFAULT NULL ,
  description text DEFAULT NULL,
  PRIMARY KEY (id) ,
  CONSTRAINT name_unique UNIQUE (name)
) ;

--
-- Table structure for table t_yak_ops_relation_project_worker_group
--

DROP TABLE IF EXISTS t_yak_ops_relation_project_worker_group;
CREATE TABLE t_yak_ops_relation_project_worker_group (
    id int NOT NULL  ,
    project_code bigint DEFAULT NULL ,
    worker_group varchar(255) NOT NULL,
    create_time timestamp DEFAULT NULL,
    update_time timestamp DEFAULT NULL,
    PRIMARY KEY (id),
    CONSTRAINT t_yak_ops_relation_project_worker_group_un UNIQUE (project_code, worker_group)
);

DROP SEQUENCE IF EXISTS t_yak_ops_access_token_id_sequence;
CREATE SEQUENCE  t_yak_ops_access_token_id_sequence;
ALTER TABLE t_yak_ops_access_token ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_access_token_id_sequence');
DROP SEQUENCE IF EXISTS t_yak_ops_alert_id_sequence;
CREATE SEQUENCE  t_yak_ops_alert_id_sequence;
ALTER TABLE t_yak_ops_alert ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_alert_id_sequence');
DROP SEQUENCE IF EXISTS t_yak_ops_alertgroup_id_sequence;
CREATE SEQUENCE  t_yak_ops_alertgroup_id_sequence;
ALTER TABLE t_yak_ops_alertgroup ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_alertgroup_id_sequence');

DROP SEQUENCE IF EXISTS t_yak_ops_command_id_sequence;
CREATE SEQUENCE  t_yak_ops_command_id_sequence;
ALTER TABLE t_yak_ops_command ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_command_id_sequence');
DROP SEQUENCE IF EXISTS t_yak_ops_datasource_id_sequence;
CREATE SEQUENCE  t_yak_ops_datasource_id_sequence;
ALTER TABLE t_yak_ops_datasource ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_datasource_id_sequence');
DROP SEQUENCE IF EXISTS t_yak_ops_workflow_definition_id_sequence;
CREATE SEQUENCE  t_yak_ops_workflow_definition_id_sequence;
ALTER TABLE t_yak_ops_workflow_definition ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_workflow_definition_id_sequence');
DROP SEQUENCE IF EXISTS t_yak_ops_workflow_definition_log_id_sequence;
CREATE SEQUENCE  t_yak_ops_workflow_definition_log_id_sequence;
ALTER TABLE t_yak_ops_workflow_definition_log ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_workflow_definition_log_id_sequence');
DROP SEQUENCE IF EXISTS t_yak_ops_task_definition_id_sequence;
CREATE SEQUENCE  t_yak_ops_task_definition_id_sequence;
ALTER TABLE t_yak_ops_task_definition ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_task_definition_id_sequence');
DROP SEQUENCE IF EXISTS t_yak_ops_task_definition_log_id_sequence;
CREATE SEQUENCE  t_yak_ops_task_definition_log_id_sequence;
ALTER TABLE t_yak_ops_task_definition_log ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_task_definition_log_id_sequence');
DROP SEQUENCE IF EXISTS t_yak_ops_workflow_task_relation_id_sequence;
CREATE SEQUENCE  t_yak_ops_workflow_task_relation_id_sequence;
ALTER TABLE t_yak_ops_workflow_task_relation ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_workflow_task_relation_id_sequence');
DROP SEQUENCE IF EXISTS t_yak_ops_workflow_task_relation_log_id_sequence;
CREATE SEQUENCE  t_yak_ops_workflow_task_relation_log_id_sequence;
ALTER TABLE t_yak_ops_workflow_task_relation_log ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_workflow_task_relation_log_id_sequence');
DROP SEQUENCE IF EXISTS t_yak_ops_workflow_instance_id_sequence;
CREATE SEQUENCE  t_yak_ops_workflow_instance_id_sequence;
ALTER TABLE t_yak_ops_workflow_instance ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_workflow_instance_id_sequence');

DROP SEQUENCE IF EXISTS t_yak_ops_project_id_sequence;
CREATE SEQUENCE  t_yak_ops_project_id_sequence;
ALTER TABLE t_yak_ops_project ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_project_id_sequence');

DROP SEQUENCE IF EXISTS t_yak_ops_queue_id_sequence;
CREATE SEQUENCE  t_yak_ops_queue_id_sequence;
ALTER TABLE t_yak_ops_queue ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_queue_id_sequence');

DROP SEQUENCE IF EXISTS t_yak_ops_relation_datasource_user_id_sequence;
CREATE SEQUENCE  t_yak_ops_relation_datasource_user_id_sequence;
ALTER TABLE t_yak_ops_relation_datasource_user ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_relation_datasource_user_id_sequence');
DROP SEQUENCE IF EXISTS t_yak_ops_relation_workflow_instance_id_sequence;
CREATE SEQUENCE  t_yak_ops_relation_workflow_instance_id_sequence;
ALTER TABLE t_yak_ops_relation_workflow_instance ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_relation_workflow_instance_id_sequence');
DROP SEQUENCE IF EXISTS t_yak_ops_relation_project_user_id_sequence;
CREATE SEQUENCE  t_yak_ops_relation_project_user_id_sequence;
ALTER TABLE t_yak_ops_relation_project_user ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_relation_project_user_id_sequence');
DROP SEQUENCE IF EXISTS t_yak_ops_relation_resources_user_id_sequence;
CREATE SEQUENCE  t_yak_ops_relation_resources_user_id_sequence;
ALTER TABLE t_yak_ops_relation_resources_user ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_relation_resources_user_id_sequence');
DROP SEQUENCE IF EXISTS t_yak_ops_relation_udfs_user_id_sequence;
CREATE SEQUENCE  t_yak_ops_relation_udfs_user_id_sequence;
ALTER TABLE t_yak_ops_relation_udfs_user ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_relation_udfs_user_id_sequence');

DROP SEQUENCE IF EXISTS t_yak_ops_resources_id_sequence;
CREATE SEQUENCE  t_yak_ops_resources_id_sequence;
ALTER TABLE t_yak_ops_resources ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_resources_id_sequence');
DROP SEQUENCE IF EXISTS t_yak_ops_schedules_id_sequence;
CREATE SEQUENCE  t_yak_ops_schedules_id_sequence;
ALTER TABLE t_yak_ops_schedules ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_schedules_id_sequence');
DROP SEQUENCE IF EXISTS t_yak_ops_task_instance_id_sequence;
CREATE SEQUENCE  t_yak_ops_task_instance_id_sequence;
ALTER TABLE t_yak_ops_task_instance ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_task_instance_id_sequence');
DROP SEQUENCE IF EXISTS t_yak_ops_tenant_id_sequence;
CREATE SEQUENCE  t_yak_ops_tenant_id_sequence;
ALTER TABLE t_yak_ops_tenant ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_tenant_id_sequence');
DROP SEQUENCE IF EXISTS t_yak_ops_udfs_id_sequence;
CREATE SEQUENCE  t_yak_ops_udfs_id_sequence;
ALTER TABLE t_yak_ops_udfs ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_udfs_id_sequence');
DROP SEQUENCE IF EXISTS t_yak_ops_user_id_sequence;
CREATE SEQUENCE  t_yak_ops_user_id_sequence;
ALTER TABLE t_yak_ops_user ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_user_id_sequence');

DROP SEQUENCE IF EXISTS t_yak_ops_version_id_sequence;
CREATE SEQUENCE  t_yak_ops_version_id_sequence;
ALTER TABLE t_yak_ops_version ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_version_id_sequence');

DROP SEQUENCE IF EXISTS t_yak_ops_worker_group_id_sequence;
CREATE SEQUENCE  t_yak_ops_worker_group_id_sequence;
ALTER TABLE t_yak_ops_worker_group ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_worker_group_id_sequence');

DROP SEQUENCE IF EXISTS t_yak_ops_project_parameter_id_sequence;
CREATE SEQUENCE  t_yak_ops_project_parameter_id_sequence;
ALTER TABLE t_yak_ops_project_parameter ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_project_parameter_id_sequence');

DROP SEQUENCE IF EXISTS t_yak_ops_project_preference_id_sequence;
CREATE SEQUENCE t_yak_ops_project_preference_id_sequence;
ALTER TABLE t_yak_ops_project_preference ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_project_preference_id_sequence');

DROP SEQUENCE IF EXISTS t_yak_ops_relation_project_worker_group_sequence;
CREATE SEQUENCE  t_yak_ops_relation_project_worker_group_sequence;
ALTER TABLE t_yak_ops_relation_project_worker_group ALTER COLUMN id SET DEFAULT NEXTVAL('t_yak_ops_relation_project_worker_group_sequence');

-- Records of t_yak_ops_user?user : admin , password : yak-ops123
INSERT INTO t_yak_ops_user(user_name, user_password, user_type, email, phone, tenant_id, state, create_time, update_time, time_zone)
VALUES ('admin', '2ab610cd98d9238d0f26cb09b9c9da8d', '0', 'xxx@qq.com', '', '-1', 1, '2018-03-27 15:48:50', '2018-10-24 17:40:22', null);

-- Records of t_yak_ops_tenant
INSERT INTO t_yak_ops_tenant(id, tenant_code, description, queue_id, create_time, update_time)
VALUES (-1, 'default', 'default tenant', '1', '2018-03-27 15:48:50', '2018-10-24 17:40:22');

-- Records of t_yak_ops_alertgroup, default admin warning group
INSERT INTO t_yak_ops_alertgroup(alert_instance_ids, create_user_id, group_name, description, create_time, update_time)
VALUES (NULL, 1, 'default admin warning group', 'default admin warning group', '2018-11-29 10:20:39', '2018-11-29 10:20:39');

-- Records of t_yak_ops_queue,default queue name : default
INSERT INTO t_yak_ops_queue(queue_name, queue, create_time, update_time)
VALUES ('default', 'default', '2018-11-29 10:22:33', '2018-11-29 10:22:33');


--
-- Table structure for table t_yak_ops_plugin_define
--

DROP TABLE IF EXISTS t_yak_ops_plugin_define;
CREATE TABLE t_yak_ops_plugin_define (
  id serial NOT NULL,
  plugin_name varchar(255) NOT NULL,
  plugin_type varchar(63) NOT NULL,
  plugin_params text NULL,
  create_time timestamp NULL,
  update_time timestamp NULL,
  CONSTRAINT t_yak_ops_plugin_define_pk PRIMARY KEY (id),
  CONSTRAINT t_yak_ops_plugin_define_un UNIQUE (plugin_name, plugin_type)
);

--
-- Table structure for table t_yak_ops_alert_plugin_instance
--

DROP TABLE IF EXISTS t_yak_ops_alert_plugin_instance;
CREATE TABLE t_yak_ops_alert_plugin_instance (
	id serial NOT NULL,
	plugin_define_id int NOT NULL,
	plugin_instance_params text NULL,
	create_time timestamp NULL,
	update_time timestamp NULL,
	instance_name varchar(255) NULL,
	CONSTRAINT t_yak_ops_alert_plugin_instance_pk PRIMARY KEY (id)
);


--
-- Table structure for table t_yak_ops_environment
--

DROP TABLE IF EXISTS t_yak_ops_environment;
CREATE TABLE t_yak_ops_environment (
  id serial NOT NULL,
  code bigint NOT NULL,
  name varchar(255) DEFAULT NULL,
  config text DEFAULT NULL,
  description text,
  operator int DEFAULT NULL,
  create_time timestamp DEFAULT NULL,
  update_time timestamp DEFAULT NULL,
  PRIMARY KEY (id),
  CONSTRAINT environment_name_unique UNIQUE (name),
  CONSTRAINT environment_code_unique UNIQUE (code)
);

--
-- Table structure for table t_yak_ops_environment_worker_group_relation
--

DROP TABLE IF EXISTS t_yak_ops_environment_worker_group_relation;
CREATE TABLE t_yak_ops_environment_worker_group_relation (
  id serial NOT NULL,
  environment_code bigint NOT NULL,
  worker_group varchar(255) NOT NULL,
  operator int DEFAULT NULL,
  create_time timestamp DEFAULT NULL,
  update_time timestamp DEFAULT NULL,
  PRIMARY KEY (id) ,
  CONSTRAINT environment_worker_group_unique UNIQUE (environment_code,worker_group)
);

--
-- Table structure for table t_yak_ops_task_group_queue
--

DROP TABLE IF EXISTS t_yak_ops_task_group_queue;
CREATE TABLE t_yak_ops_task_group_queue (
   id serial NOT NULL,
   task_id      int DEFAULT NULL ,
   task_name    VARCHAR(255) DEFAULT NULL ,
   group_id     int DEFAULT NULL ,
   workflow_instance_id   int DEFAULT NULL ,
   priority     int DEFAULT '0' ,
   status       int DEFAULT '-1' ,
   force_start  int DEFAULT '0' ,
   in_queue     int DEFAULT '0' ,
   create_time  timestamp DEFAULT NULL ,
   update_time  timestamp DEFAULT NULL ,
   PRIMARY KEY (id)
);

create index idx_t_yak_ops_task_group_queue_in_queue on t_yak_ops_task_group_queue(in_queue);
create index idx_t_yak_ops_task_group_queue_task_id on t_yak_ops_task_group_queue(task_id);
create index idx_t_yak_ops_task_group_queue_group_id on t_yak_ops_task_group_queue(group_id);
create index idx_t_yak_ops_task_group_queue_status on t_yak_ops_task_group_queue(status);
create index idx_t_yak_ops_task_group_queue_workflow_instance_id on t_yak_ops_task_group_queue(workflow_instance_id);

--
-- Table structure for table t_yak_ops_task_group
--

DROP TABLE IF EXISTS t_yak_ops_task_group;
CREATE TABLE t_yak_ops_task_group (
   id serial NOT NULL,
   name        varchar(255) DEFAULT NULL ,
   description varchar(255) DEFAULT NULL ,
   group_size  int NOT NULL ,
   project_code bigint DEFAULT '0' ,
   use_size    int DEFAULT '0' ,
   user_id     int DEFAULT NULL ,
   status      int DEFAULT '1'  ,
   create_time timestamp DEFAULT NULL ,
   update_time timestamp DEFAULT NULL ,
   PRIMARY KEY(id)
);

-- ----------------------------
-- Table structure for t_yak_ops_audit_log
-- ----------------------------
DROP TABLE IF EXISTS t_yak_ops_audit_log;
CREATE TABLE t_yak_ops_audit_log (
    id serial NOT NULL,
    user_id         int NOT NULL,
    model_id        bigint NOT NULL,
    model_name      VARCHAR(255) NOT NULL,
    model_type      VARCHAR(255) NOT NULL,
    operation_type  VARCHAR(255) NOT NULL,
    description     VARCHAR(255) NOT NULL,
    latency         int NOT NULL,
    detail          VARCHAR(255) DEFAULT NULL,
    create_time     timestamp DEFAULT NULL ,
    PRIMARY KEY (id)
);

--
-- Table structure for table t_yak_ops_k8s
--

DROP TABLE IF EXISTS t_yak_ops_k8s;
CREATE TABLE t_yak_ops_k8s (
   id serial NOT NULL,
   k8s_name    VARCHAR(255) DEFAULT NULL ,
   k8s_config  text ,
   create_time timestamp DEFAULT NULL ,
   update_time timestamp DEFAULT NULL ,
   PRIMARY KEY (id)
);

--
-- Table structure for table t_yak_ops_k8s_namespace
--

DROP TABLE IF EXISTS t_yak_ops_k8s_namespace;
CREATE TABLE t_yak_ops_k8s_namespace (
   id serial NOT NULL,
   code               bigint  NOT NULL,
   namespace          varchar(255) DEFAULT NULL ,
   user_id            int DEFAULT NULL,
   cluster_code       bigint  NOT NULL,
   create_time        timestamp DEFAULT NULL ,
   update_time        timestamp DEFAULT NULL ,
   PRIMARY KEY (id) ,
   CONSTRAINT k8s_namespace_unique UNIQUE (namespace,cluster_code)
);


--
-- Table structure for table t_yak_ops_relation_namespace_user
--

DROP TABLE IF EXISTS t_yak_ops_relation_namespace_user;
CREATE TABLE t_yak_ops_relation_namespace_user (
    id serial NOT NULL,
    user_id           int DEFAULT NULL ,
    namespace_id      int DEFAULT NULL ,
    perm              int DEFAULT NULL ,
    create_time       timestamp DEFAULT NULL ,
    update_time       timestamp DEFAULT NULL ,
    PRIMARY KEY (id) ,
    CONSTRAINT namespace_user_unique UNIQUE (user_id,namespace_id)
);

-- ----------------------------
-- Table structure for t_yak_ops_alert_send_status
-- ----------------------------
DROP TABLE IF EXISTS t_yak_ops_alert_send_status;
CREATE TABLE t_yak_ops_alert_send_status (
    id                           serial NOT NULL,
    alert_id                     int NOT NULL,
    alert_plugin_instance_id     int NOT NULL,
    send_status                  int DEFAULT '0',
    log                          text,
    create_time                  timestamp DEFAULT NULL,
    PRIMARY KEY (id),
    CONSTRAINT alert_send_status_unique UNIQUE (alert_id,alert_plugin_instance_id)
);


--
-- Table structure for table t_yak_ops_cluster
--

DROP TABLE IF EXISTS t_yak_ops_cluster;
CREATE TABLE t_yak_ops_cluster(
                             id          serial NOT NULL,
                             code        bigint NOT NULL,
                             name        varchar(255) DEFAULT NULL,
                             config      text         DEFAULT NULL,
                             description text,
                             operator    int          DEFAULT NULL,
                             create_time timestamp    DEFAULT NULL,
                             update_time timestamp    DEFAULT NULL,
                             PRIMARY KEY (id),
                             CONSTRAINT cluster_name_unique UNIQUE (name),
                             CONSTRAINT cluster_code_unique UNIQUE (code)
);

--
-- Table structure for t_yak_ops_fav_task
--

DROP TABLE IF EXISTS t_yak_ops_fav_task;
CREATE TABLE t_yak_ops_fav_task
(
    id        serial      NOT NULL,
    task_type varchar(64) NOT NULL,
    user_id   int         NOT NULL,
    PRIMARY KEY (id)
);

DROP TABLE IF EXISTS t_yak_ops_relation_sub_workflow;
CREATE TABLE t_yak_ops_relation_sub_workflow (
    id        serial      NOT NULL,
    parent_workflow_instance_id BIGINT NOT NULL,
    parent_task_code BIGINT NOT NULL,
    sub_workflow_instance_id BIGINT NOT NULL,
    PRIMARY KEY (id)
);
CREATE INDEX idx_parent_workflow_instance_id ON t_yak_ops_relation_sub_workflow (parent_workflow_instance_id);
CREATE INDEX idx_parent_task_code ON t_yak_ops_relation_sub_workflow (parent_task_code);
CREATE INDEX idx_sub_workflow_instance_id ON t_yak_ops_relation_sub_workflow (sub_workflow_instance_id);

-- ----------------------------
-- Table structure for t_yak_ops_workflow_task_lineage
-- ----------------------------
DROP TABLE IF EXISTS t_yak_ops_workflow_task_lineage;
CREATE TABLE t_yak_ops_workflow_task_lineage (
    id SERIAL NOT NULL,
    workflow_definition_code bigint NOT NULL DEFAULT 0,
    workflow_definition_version int NOT NULL DEFAULT 0,
    task_definition_code bigint NOT NULL DEFAULT 0,
    task_definition_version int NOT NULL DEFAULT 0,
    dept_project_code bigint NOT NULL DEFAULT 0,
    dept_workflow_definition_code bigint NOT NULL DEFAULT 0,
    dept_task_definition_code bigint NOT NULL DEFAULT 0,
    create_time timestamp NOT NULL DEFAULT current_timestamp,
    update_time timestamp NOT NULL DEFAULT current_timestamp,
    PRIMARY KEY (id)
);

create index idx_workflow_code_version on t_yak_ops_workflow_task_lineage (workflow_definition_code,workflow_definition_version);
create index idx_task_code_version on t_yak_ops_workflow_task_lineage (task_definition_code,task_definition_version);
create index idx_dept_code on t_yak_ops_workflow_task_lineage (dept_project_code,dept_workflow_definition_code,dept_task_definition_code);

DROP TABLE IF EXISTS t_yak_ops_jdbc_registry_data;
create table t_yak_ops_jdbc_registry_data
(
    id               bigserial not null,
    data_key         varchar   not null,
    data_value       text      not null,
    data_type        varchar   not null,
    client_id        bigint    not null,
    create_time      timestamp not null default current_timestamp,
    last_update_time timestamp not null default current_timestamp,
    primary key (id)
);
create unique index uk_t_yak_ops_jdbc_registry_dataKey on t_yak_ops_jdbc_registry_data (data_key);


DROP TABLE IF EXISTS t_yak_ops_jdbc_registry_lock;
create table t_yak_ops_jdbc_registry_lock
(
    id          bigserial not null,
    lock_key    varchar   not null,
    lock_owner  varchar   not null,
    client_id   bigint    not null,
    create_time timestamp not null default current_timestamp,
    primary key (id)
);
create unique index uk_t_yak_ops_jdbc_registry_lockKey on t_yak_ops_jdbc_registry_lock (lock_key);


DROP TABLE IF EXISTS t_yak_ops_jdbc_registry_client_heartbeat;
create table t_yak_ops_jdbc_registry_client_heartbeat
(
    id                  bigint    not null,
    client_name         varchar   not null,
    last_heartbeat_time bigint    not null,
    connection_config   text      not null,
    create_time         timestamp not null default current_timestamp,
    primary key (id)
);

DROP TABLE IF EXISTS t_yak_ops_jdbc_registry_data_change_event;
create table t_yak_ops_jdbc_registry_data_change_event
(
    id                 bigserial not null,
    event_type         varchar   not null,
    jdbc_registry_data text      not null,
    create_time        timestamp not null default current_timestamp,
    primary key (id)
);

-- User-scoped preferences; safe for existing databases and fresh installations.
CREATE TABLE IF NOT EXISTS t_yak_ops_user_preference (
    id BIGSERIAL PRIMARY KEY,
    user_id INT NOT NULL,
    scene VARCHAR(64) NOT NULL,
    item_key VARCHAR(128) NOT NULL,
    favorite BOOLEAN NOT NULL DEFAULT FALSE,
    sort_order INT NOT NULL DEFAULT 0,
    use_count BIGINT NOT NULL DEFAULT 0,
    last_used_time TIMESTAMP(3) DEFAULT NULL,
    create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_pref_user_scene_item UNIQUE (user_id, scene, item_key)
);
CREATE INDEX IF NOT EXISTS idx_pref_user_scene_fav
    ON t_yak_ops_user_preference (user_id, scene, favorite, sort_order);


-- CDC execution and table metric reports
DROP TABLE IF EXISTS t_yak_ops_data_sync_table_report;
DROP TABLE IF EXISTS t_yak_ops_data_sync_execution_report;

CREATE TABLE t_yak_ops_data_sync_execution_report (
    id BIGSERIAL PRIMARY KEY,
    execution_id VARCHAR(64) NOT NULL UNIQUE,
    task_instance_id INTEGER NOT NULL,
    submitted_at BIGINT NOT NULL DEFAULT 0,
    job_id VARCHAR(64) NOT NULL,
    deployment_mode VARCHAR(32) NOT NULL,
    cluster_id VARCHAR(128),
    execution_state VARCHAR(32) NOT NULL,
    metrics_state VARCHAR(32) NOT NULL,
    report_version SMALLINT NOT NULL DEFAULT 1,
    latest_sequence BIGINT NOT NULL DEFAULT 0,
    latest_collected_at BIGINT,
    latest_snapshot_json TEXT,
    final_sequence BIGINT,
    final_collected_at BIGINT,
    final_snapshot_json TEXT,
    finalized BOOLEAN NOT NULL DEFAULT FALSE,
    last_metrics_error VARCHAR(1000),
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_data_sync_report_task_submitted
    ON t_yak_ops_data_sync_execution_report(task_instance_id, submitted_at, create_time);
CREATE INDEX idx_data_sync_report_job_id
    ON t_yak_ops_data_sync_execution_report(job_id);

CREATE TABLE t_yak_ops_data_sync_table_report (
    id BIGSERIAL PRIMARY KEY,
    execution_id VARCHAR(64) NOT NULL,
    table_key CHAR(64) NOT NULL,
    source_table VARCHAR(512),
    sink_table VARCHAR(512),
    latest_metrics_json TEXT,
    final_metrics_json TEXT,
    latest_sequence BIGINT NOT NULL DEFAULT 0,
    latest_collected_at BIGINT,
    final_collected_at BIGINT,
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_data_sync_execution_table UNIQUE (execution_id, table_key)
);

CREATE INDEX idx_data_sync_table_report_execution
    ON t_yak_ops_data_sync_table_report(execution_id);

-- CDC checkpoint and Savepoint recovery points
DROP TABLE IF EXISTS t_yak_ops_data_sync_recovery_point;
CREATE TABLE t_yak_ops_data_sync_recovery_point (
    id BIGSERIAL PRIMARY KEY,
    task_instance_id INTEGER NOT NULL,
    project_code BIGINT NOT NULL,
    task_code BIGINT NOT NULL,
    task_definition_version INTEGER NOT NULL,
    execution_id VARCHAR(64),
    job_id VARCHAR(64),
    recovery_point_id VARCHAR(128) NOT NULL UNIQUE,
    checkpoint_id VARCHAR(64),
    runtime_mode VARCHAR(32) NOT NULL,
    recovery_type VARCHAR(32) NOT NULL,
    restore_path VARCHAR(2048),
    state VARCHAR(16) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMP,
    used_by_workflow_instance_id INTEGER,
    used_by_instance_id INTEGER,
    used_at TIMESTAMP
);
CREATE INDEX idx_data_sync_recovery_state_created
    ON t_yak_ops_data_sync_recovery_point(state, completed_at);
CREATE INDEX idx_data_sync_recovery_task_instance
    ON t_yak_ops_data_sync_recovery_point(task_instance_id, state, completed_at);
CREATE INDEX idx_data_sync_recovery_used_workflow
    ON t_yak_ops_data_sync_recovery_point(used_by_workflow_instance_id);
CREATE INDEX idx_data_sync_recovery_used_instance
    ON t_yak_ops_data_sync_recovery_point(used_by_instance_id);



-- CDC Source Offset time-series history
CREATE TABLE t_yak_ops_data_sync_offset_point (
    id BIGSERIAL PRIMARY KEY,
    execution_id VARCHAR(64) NOT NULL,
    source_key VARCHAR(256) NOT NULL,
    sequence BIGINT NOT NULL,
    collected_at BIGINT NOT NULL,
    offset_type VARCHAR(32) NOT NULL,
    display_value VARCHAR(512) NOT NULL,
    position_value DECIMAL(38,0) NOT NULL,
    position_unit VARCHAR(32),
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_data_sync_offset_execution_source_sequence
        UNIQUE (execution_id, source_key, sequence)
);
CREATE INDEX idx_data_sync_offset_execution_collected
    ON t_yak_ops_data_sync_offset_point(execution_id, collected_at);


-- ----------------------------
-- Data Service
-- ----------------------------
CREATE TABLE IF NOT EXISTS t_yak_ops_data_service_api (
  id BIGSERIAL PRIMARY KEY,
  project_code BIGINT NOT NULL,
  name VARCHAR(128) NOT NULL,
  path VARCHAR(255) NOT NULL,
  data_source_id BIGINT NOT NULL,
  sql_text TEXT NOT NULL,
  max_rows INT NOT NULL DEFAULT 1000,
  timeout_seconds INT NOT NULL DEFAULT 30,
  pagination_enabled BOOLEAN NOT NULL DEFAULT FALSE,
  enabled BOOLEAN NOT NULL DEFAULT FALSE,
  auth_mode VARCHAR(16) NOT NULL DEFAULT 'NONE',
  cache_enabled BOOLEAN NOT NULL DEFAULT FALSE,
  cache_ttl_seconds INT NOT NULL DEFAULT 60,
  cache_max_entries INT NOT NULL DEFAULT 200,
  circuit_breaker_enabled BOOLEAN NOT NULL DEFAULT FALSE,
  circuit_failure_threshold INT NOT NULL DEFAULT 5,
  circuit_recovery_seconds INT NOT NULL DEFAULT 30,
  runtime_generation BIGINT NOT NULL DEFAULT 1,
  published_version_id BIGINT DEFAULT NULL,
  published_version_no INT DEFAULT NULL,
  draft_dirty BOOLEAN NOT NULL DEFAULT TRUE,
  description VARCHAR(500) DEFAULT NULL,
  filter_config_json TEXT DEFAULT NULL,
  directory VARCHAR(128) DEFAULT NULL,
  tags VARCHAR(500) DEFAULT NULL,
  owner VARCHAR(64) DEFAULT NULL,
  visibility VARCHAR(16) NOT NULL DEFAULT 'PROJECT',
  source_type VARCHAR(64) DEFAULT NULL,
  source_ref VARCHAR(128) DEFAULT NULL,
  source_revision_id BIGINT DEFAULT NULL,
  source_revision_no INT DEFAULT NULL,
  create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_yak_ops_data_service_path UNIQUE (path),
  CONSTRAINT uk_yak_ops_data_service_source UNIQUE (source_type, source_ref)
);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_ds ON t_yak_ops_data_service_api(data_source_id);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_project_update ON t_yak_ops_data_service_api(project_code, update_time, id);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_project_enabled ON t_yak_ops_data_service_api(project_code, enabled);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_project_directory ON t_yak_ops_data_service_api(project_code, directory);

CREATE TABLE IF NOT EXISTS t_yak_ops_data_service_api_key (
  id BIGSERIAL PRIMARY KEY,
  api_id BIGINT DEFAULT NULL,
  consumer_id BIGINT DEFAULT NULL,
  name VARCHAR(128) NOT NULL,
  key_prefix VARCHAR(24) NOT NULL,
  key_hash CHAR(64) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  rate_limit_per_minute INT NOT NULL DEFAULT 60,
  expires_at TIMESTAMP(3) DEFAULT NULL,
  last_used_at TIMESTAMP(3) DEFAULT NULL,
  create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_yak_ops_data_service_key_hash UNIQUE (key_hash)
);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_key_api ON t_yak_ops_data_service_api_key(api_id);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_key_consumer ON t_yak_ops_data_service_api_key(consumer_id, enabled);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_key_expire ON t_yak_ops_data_service_api_key(expires_at);

CREATE TABLE IF NOT EXISTS t_yak_ops_data_service_documentation (
  api_id BIGINT PRIMARY KEY,
  sql_hash CHAR(64) DEFAULT NULL,
  parameter_schema_json TEXT DEFAULT NULL,
  response_schema_json TEXT DEFAULT NULL,
  update_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS t_yak_ops_data_service_call_log (
  id BIGSERIAL PRIMARY KEY,
  project_code BIGINT NOT NULL,
  api_id BIGINT NOT NULL,
  service_name VARCHAR(128) NOT NULL,
  service_path VARCHAR(255) NOT NULL,
  request_id VARCHAR(64) DEFAULT NULL,
  caller_type VARCHAR(32) NOT NULL DEFAULT 'PUBLIC',
  api_key_id BIGINT DEFAULT NULL,
  api_key_name VARCHAR(128) DEFAULT NULL,
  api_key_prefix VARCHAR(24) DEFAULT NULL,
  consumer_id BIGINT DEFAULT NULL,
  client_ip VARCHAR(64) DEFAULT NULL,
  params_json TEXT DEFAULT NULL,
  success BOOLEAN NOT NULL DEFAULT FALSE,
  http_status INT DEFAULT NULL,
  error_code VARCHAR(32) DEFAULT NULL,
  duration_ms BIGINT NOT NULL DEFAULT 0,
  row_count INT NOT NULL DEFAULT 0,
  error_message VARCHAR(1000) DEFAULT NULL,
  create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_log_api_time ON t_yak_ops_data_service_call_log(api_id, create_time, id);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_log_project_time ON t_yak_ops_data_service_call_log(project_code, create_time, id);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_log_project_api_time ON t_yak_ops_data_service_call_log(project_code, api_id, create_time, id);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_log_success_time ON t_yak_ops_data_service_call_log(success, create_time, id);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_log_time ON t_yak_ops_data_service_call_log(create_time);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_log_request ON t_yak_ops_data_service_call_log(request_id);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_log_consumer ON t_yak_ops_data_service_call_log(project_code, consumer_id, create_time, id);

CREATE TABLE IF NOT EXISTS t_yak_ops_data_service_rate_window (
  api_key_id BIGINT NOT NULL,
  window_minute BIGINT NOT NULL,
  request_count INT NOT NULL DEFAULT 0,
  update_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (api_key_id, window_minute)
);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_rate_window_minute ON t_yak_ops_data_service_rate_window(window_minute);

CREATE TABLE IF NOT EXISTS t_yak_ops_data_service_call_log_hourly (
  project_code BIGINT NOT NULL,
  api_id BIGINT NOT NULL,
  bucket_hour TIMESTAMP NOT NULL,
  service_name VARCHAR(128) NOT NULL,
  service_path VARCHAR(255) NOT NULL,
  total_calls BIGINT NOT NULL DEFAULT 0,
  success_calls BIGINT NOT NULL DEFAULT 0,
  failure_calls BIGINT NOT NULL DEFAULT 0,
  total_duration_ms BIGINT NOT NULL DEFAULT 0,
  total_rows BIGINT NOT NULL DEFAULT 0,
  first_call_at TIMESTAMP(3) DEFAULT NULL,
  last_call_at TIMESTAMP(3) DEFAULT NULL,
  last_success_at TIMESTAMP(3) DEFAULT NULL,
  last_failure_at TIMESTAMP(3) DEFAULT NULL,
  update_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (project_code, api_id, bucket_hour)
);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_rollup_project_hour ON t_yak_ops_data_service_call_log_hourly(project_code, bucket_hour);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_rollup_api_hour ON t_yak_ops_data_service_call_log_hourly(project_code, api_id, bucket_hour);

CREATE TABLE IF NOT EXISTS t_yak_ops_data_service_ip_access_policy (
  api_id BIGINT PRIMARY KEY,
  mode VARCHAR(16) NOT NULL DEFAULT 'NONE',
  update_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS t_yak_ops_data_service_ip_access_rule (
  id BIGSERIAL PRIMARY KEY,
  api_id BIGINT NOT NULL,
  rule_type VARCHAR(16) NOT NULL,
  network_cidr VARCHAR(80) NOT NULL,
  description VARCHAR(255) DEFAULT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  expires_at TIMESTAMP(3) DEFAULT NULL,
  create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_yak_ops_data_service_ip_rule UNIQUE (api_id, rule_type, network_cidr)
);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_ip_rule_active ON t_yak_ops_data_service_ip_access_rule(api_id, rule_type, enabled, expires_at);

CREATE TABLE IF NOT EXISTS t_yak_ops_data_service_consumer (
  id BIGSERIAL PRIMARY KEY,
  project_code BIGINT NOT NULL,
  name VARCHAR(128) NOT NULL,
  description VARCHAR(500) DEFAULT NULL,
  access_scope VARCHAR(16) NOT NULL DEFAULT 'SELECTED',
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  default_rate_limit_per_minute INT NOT NULL DEFAULT 60,
  create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_yak_ops_data_service_consumer_name UNIQUE (project_code, name)
);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_consumer_project ON t_yak_ops_data_service_consumer(project_code, update_time, id);

CREATE TABLE IF NOT EXISTS t_yak_ops_data_service_consumer_api_grant (
  id BIGSERIAL PRIMARY KEY,
  consumer_id BIGINT NOT NULL,
  api_id BIGINT NOT NULL,
  create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_yak_ops_data_service_consumer_api UNIQUE (consumer_id, api_id)
);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_grant_api ON t_yak_ops_data_service_consumer_api_grant(api_id, consumer_id);

CREATE TABLE IF NOT EXISTS t_yak_ops_data_service_consumer_ip_access_policy (
  consumer_id BIGINT PRIMARY KEY,
  mode VARCHAR(16) NOT NULL DEFAULT 'NONE',
  update_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS t_yak_ops_data_service_consumer_ip_access_rule (
  id BIGSERIAL PRIMARY KEY,
  consumer_id BIGINT NOT NULL,
  rule_type VARCHAR(16) NOT NULL,
  network_cidr VARCHAR(80) NOT NULL,
  description VARCHAR(255) DEFAULT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  expires_at TIMESTAMP(3) DEFAULT NULL,
  create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_yak_ops_data_service_consumer_ip_rule UNIQUE (consumer_id, rule_type, network_cidr)
);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_consumer_ip_active ON t_yak_ops_data_service_consumer_ip_access_rule(consumer_id, rule_type, enabled, expires_at);

CREATE TABLE IF NOT EXISTS t_yak_ops_data_service_api_version (
  id BIGSERIAL PRIMARY KEY,
  api_id BIGINT NOT NULL,
  project_code BIGINT NOT NULL,
  version_no INT NOT NULL,
  name VARCHAR(128) NOT NULL,
  path VARCHAR(255) NOT NULL,
  data_source_id BIGINT NOT NULL,
  sql_text TEXT NOT NULL,
  max_rows INT NOT NULL DEFAULT 1000,
  timeout_seconds INT NOT NULL DEFAULT 30,
  pagination_enabled BOOLEAN NOT NULL DEFAULT FALSE,
  description VARCHAR(500) DEFAULT NULL,
  filter_config_json TEXT DEFAULT NULL,
  source_type VARCHAR(64) DEFAULT NULL,
  source_ref VARCHAR(128) DEFAULT NULL,
  source_revision_id BIGINT DEFAULT NULL,
  source_revision_no INT DEFAULT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'PUBLISHED',
  create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_yak_ops_data_service_version UNIQUE (api_id, version_no)
);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_version_path ON t_yak_ops_data_service_api_version(path, status);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_version_project ON t_yak_ops_data_service_api_version(project_code, api_id, version_no);

CREATE TABLE IF NOT EXISTS t_yak_ops_data_service_mask_policy (
  id BIGSERIAL PRIMARY KEY,
  project_code BIGINT NOT NULL,
  name VARCHAR(128) NOT NULL,
  mask_type VARCHAR(32) NOT NULL,
  pattern VARCHAR(300) DEFAULT NULL,
  replacement VARCHAR(100) DEFAULT NULL,
  description VARCHAR(500) DEFAULT NULL,
  builtin BOOLEAN NOT NULL DEFAULT FALSE,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_yak_ops_data_service_mask_policy_name UNIQUE (project_code, name)
);

CREATE TABLE IF NOT EXISTS t_yak_ops_data_service_alert_rule (
  id BIGSERIAL PRIMARY KEY,
  project_code BIGINT NOT NULL,
  api_id BIGINT NOT NULL,
  name VARCHAR(128) NOT NULL,
  metric VARCHAR(32) NOT NULL,
  threshold_value DECIMAL(14,2) NOT NULL,
  window_minutes INT NOT NULL DEFAULT 5,
  min_samples INT NOT NULL DEFAULT 5,
  cooldown_seconds INT NOT NULL DEFAULT 300,
  notify_in_site BOOLEAN NOT NULL DEFAULT TRUE,
  webhook_url VARCHAR(500) DEFAULT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  last_triggered_at TIMESTAMP(3) DEFAULT NULL,
  create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_alert_rule_api ON t_yak_ops_data_service_alert_rule(api_id, enabled);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_alert_rule_project ON t_yak_ops_data_service_alert_rule(project_code, api_id);

CREATE TABLE IF NOT EXISTS t_yak_ops_data_service_alert_event (
  id BIGSERIAL PRIMARY KEY,
  project_code BIGINT NOT NULL,
  api_id BIGINT NOT NULL,
  rule_id BIGINT NOT NULL,
  rule_name VARCHAR(128) NOT NULL,
  metric VARCHAR(32) NOT NULL,
  threshold_value DECIMAL(14,2) NOT NULL,
  observed_value DECIMAL(14,2) NOT NULL,
  sample_count INT NOT NULL DEFAULT 0,
  window_minutes INT NOT NULL DEFAULT 0,
  message VARCHAR(1000) NOT NULL,
  webhook_status VARCHAR(16) NOT NULL DEFAULT 'SKIPPED',
  webhook_error VARCHAR(500) DEFAULT NULL,
  acknowledged BOOLEAN NOT NULL DEFAULT FALSE,
  acknowledged_at TIMESTAMP(3) DEFAULT NULL,
  create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_alert_event_project ON t_yak_ops_data_service_alert_event(project_code, create_time, id);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_alert_event_api ON t_yak_ops_data_service_alert_event(api_id, create_time, id);
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_alert_event_unread ON t_yak_ops_data_service_alert_event(project_code, acknowledged, create_time);

-- ----------------------------
-- Data quality management
-- ----------------------------
CREATE TABLE IF NOT EXISTS t_yak_ops_quality_rule (
    id BIGSERIAL PRIMARY KEY,
    project_code BIGINT NOT NULL,
    dimension_table_id VARCHAR(32) NOT NULL,
    field_name VARCHAR(256),
    rule_name VARCHAR(200) NOT NULL,
    template_code VARCHAR(64) NOT NULL,
    template_name VARCHAR(100) NOT NULL,
    rule_scope VARCHAR(20) NOT NULL,
    quality_dimension VARCHAR(40) NOT NULL,
    severity VARCHAR(20) NOT NULL DEFAULT 'WEAK',
    compare_mode VARCHAR(20) NOT NULL DEFAULT 'FIXED',
    baseline_days INT NOT NULL DEFAULT 1,
    thresholds_json TEXT NOT NULL,
    threshold_summary VARCHAR(500),
    params_json TEXT,
    description VARCHAR(500),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    config_source VARCHAR(40) NOT NULL DEFAULT 'DATA_QUALITY',
    owner_name VARCHAR(128),
    created_by VARCHAR(128),
    updated_by VARCHAR(128),
    create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_quality_rule_project_table ON t_yak_ops_quality_rule(project_code, dimension_table_id);
CREATE INDEX IF NOT EXISTS idx_quality_rule_project_template ON t_yak_ops_quality_rule(project_code, template_code);
CREATE INDEX IF NOT EXISTS idx_quality_rule_project_enabled ON t_yak_ops_quality_rule(project_code, enabled);

CREATE TABLE IF NOT EXISTS t_yak_ops_quality_monitor (
    id BIGSERIAL PRIMARY KEY,
    project_code BIGINT NOT NULL,
    monitor_name VARCHAR(100) NOT NULL,
    description VARCHAR(500),
    dimension_table_id VARCHAR(32) NOT NULL,
    where_clause TEXT,
    owner_name VARCHAR(128) NOT NULL,
    block_enforcement_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    block_policy_json TEXT NOT NULL,
    alert_policy_json TEXT NOT NULL,
    alert_group_id INT,
    worker_group VARCHAR(255) NOT NULL DEFAULT 'default',
    tenant_code VARCHAR(255) NOT NULL DEFAULT 'default',
    task_code BIGINT NOT NULL,
    workflow_definition_code BIGINT NOT NULL,
    revision INT NOT NULL DEFAULT 1,
    last_check_result VARCHAR(20) NOT NULL DEFAULT 'NOT_RUN',
    last_execution_no VARCHAR(64),
    last_run_time TIMESTAMP(3),
    created_by VARCHAR(128),
    updated_by VARCHAR(128),
    create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_quality_monitor_project_name UNIQUE (project_code, monitor_name),
    CONSTRAINT uk_quality_monitor_project_task UNIQUE (project_code, task_code)
);
CREATE INDEX IF NOT EXISTS idx_quality_monitor_project_table ON t_yak_ops_quality_monitor(project_code, dimension_table_id);

CREATE TABLE IF NOT EXISTS t_yak_ops_quality_monitor_rule (
    id BIGSERIAL PRIMARY KEY,
    project_code BIGINT NOT NULL,
    monitor_id BIGINT NOT NULL,
    rule_id BIGINT NOT NULL,
    create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_quality_monitor_rule UNIQUE (monitor_id, rule_id)
);
CREATE INDEX IF NOT EXISTS idx_quality_monitor_rule_rule ON t_yak_ops_quality_monitor_rule(project_code, rule_id);

CREATE TABLE IF NOT EXISTS t_yak_ops_quality_monitor_compare_dataset (
    id BIGSERIAL PRIMARY KEY,
    project_code BIGINT NOT NULL,
    monitor_id BIGINT NOT NULL,
    compare_name VARCHAR(100) NOT NULL,
    dimension_table_id VARCHAR(32) NOT NULL,
    filter_condition TEXT,
    created_by VARCHAR(128),
    updated_by VARCHAR(128),
    create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_quality_compare_dataset_name UNIQUE (monitor_id, compare_name)
);
CREATE INDEX IF NOT EXISTS idx_quality_compare_dataset_monitor
    ON t_yak_ops_quality_monitor_compare_dataset(project_code, monitor_id);

CREATE TABLE IF NOT EXISTS t_yak_ops_quality_tag (
    id BIGSERIAL PRIMARY KEY,
    project_code BIGINT NOT NULL,
    tag_name VARCHAR(50) NOT NULL,
    color VARCHAR(32),
    created_by VARCHAR(128),
    create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_quality_tag_project_name UNIQUE (project_code, tag_name)
);

CREATE TABLE IF NOT EXISTS t_yak_ops_quality_rule_tag (
    id BIGSERIAL PRIMARY KEY,
    project_code BIGINT NOT NULL,
    rule_id BIGINT NOT NULL,
    tag_id BIGINT NOT NULL,
    create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_quality_rule_tag UNIQUE (rule_id, tag_id)
);
CREATE INDEX IF NOT EXISTS idx_quality_rule_tag_project_tag ON t_yak_ops_quality_rule_tag(project_code, tag_id);

CREATE TABLE IF NOT EXISTS t_yak_ops_quality_monitor_tag (
    id BIGSERIAL PRIMARY KEY,
    project_code BIGINT NOT NULL,
    monitor_id BIGINT NOT NULL,
    tag_id BIGINT NOT NULL,
    create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_quality_monitor_tag UNIQUE (monitor_id, tag_id)
);
CREATE INDEX IF NOT EXISTS idx_quality_monitor_tag_project_tag ON t_yak_ops_quality_monitor_tag(project_code, tag_id);

CREATE TABLE IF NOT EXISTS t_yak_ops_quality_execution (
    id BIGSERIAL PRIMARY KEY,
    project_code BIGINT NOT NULL,
    execution_no VARCHAR(64) NOT NULL,
    monitor_id BIGINT NOT NULL,
    monitor_name VARCHAR(100) NOT NULL,
    dimension_table_id VARCHAR(32) NOT NULL,
    publish_id VARCHAR(32) NOT NULL,
    datasource_id INT NOT NULL,
    datasource_name VARCHAR(128),
    database_name VARCHAR(128),
    table_name VARCHAR(256) NOT NULL,
    table_cn_name VARCHAR(255),
    where_clause TEXT,
    table_owner VARCHAR(128),
    monitor_owner VARCHAR(128),
    business_date DATE NOT NULL,
    trigger_type VARCHAR(20) NOT NULL,
    source_workflow_definition_code BIGINT,
    source_task_code BIGINT,
    source_workflow_instance_id INT,
    source_task_instance_id INT,
    task_instance_id INT,
    workflow_instance_id INT,
    execution_status VARCHAR(20) NOT NULL DEFAULT 'WAITING',
    check_result VARCHAR(20) NOT NULL DEFAULT 'RUNNING',
    total_rules INT NOT NULL DEFAULT 0,
    passed_rules INT NOT NULL DEFAULT 0,
    orange_rules INT NOT NULL DEFAULT 0,
    red_rules INT NOT NULL DEFAULT 0,
    check_failed_rules INT NOT NULL DEFAULT 0,
    not_run_rules INT NOT NULL DEFAULT 0,
    issue_disposition VARCHAR(30) NOT NULL DEFAULT 'NONE',
    operator_name VARCHAR(128) NOT NULL,
    queued_at TIMESTAMP(3) NOT NULL,
    started_at TIMESTAMP(3),
    finished_at TIMESTAMP(3),
    duration_ms BIGINT,
    error_message VARCHAR(1000),
    task_params_snapshot TEXT,
    alert_group_id INT,
    create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_quality_execution_project_no UNIQUE (project_code, execution_no),
    CONSTRAINT uk_quality_execution_source_task UNIQUE (project_code, monitor_id, source_task_instance_id)
);
CREATE INDEX IF NOT EXISTS idx_quality_execution_monitor_time ON t_yak_ops_quality_execution(project_code, monitor_id, queued_at);
CREATE INDEX IF NOT EXISTS idx_quality_execution_status_time ON t_yak_ops_quality_execution(project_code, execution_status, queued_at);
CREATE INDEX IF NOT EXISTS idx_quality_execution_result_time ON t_yak_ops_quality_execution(project_code, check_result, queued_at);
CREATE INDEX IF NOT EXISTS idx_quality_execution_task_instance ON t_yak_ops_quality_execution(project_code, task_instance_id);
CREATE INDEX IF NOT EXISTS idx_quality_execution_workflow_instance ON t_yak_ops_quality_execution(project_code, workflow_instance_id);
CREATE INDEX IF NOT EXISTS idx_quality_execution_business_date ON t_yak_ops_quality_execution(project_code, business_date, execution_status);
CREATE INDEX IF NOT EXISTS idx_quality_execution_table_date ON t_yak_ops_quality_execution(project_code, dimension_table_id, business_date);

CREATE TABLE IF NOT EXISTS t_yak_ops_quality_rule_execution (
    id BIGSERIAL PRIMARY KEY,
    project_code BIGINT NOT NULL,
    execution_id BIGINT NOT NULL,
    rule_id BIGINT,
    rule_name VARCHAR(200) NOT NULL,
    template_code VARCHAR(64),
    template_name VARCHAR(100),
    rule_scope VARCHAR(20),
    quality_dimension VARCHAR(40),
    severity VARCHAR(20),
    field_name VARCHAR(256),
    owner_name VARCHAR(128),
    thresholds_json TEXT,
    threshold_summary VARCHAR(500),
    check_result VARCHAR(20) NOT NULL,
    issue_disposition VARCHAR(30) NOT NULL DEFAULT 'NONE',
    handle_status VARCHAR(20) NOT NULL DEFAULT 'NONE',
    metric_value VARCHAR(256),
    raw_metric_value VARCHAR(256),
    baseline_value VARCHAR(256),
    baseline_date DATE,
    baseline_missing BOOLEAN NOT NULL DEFAULT FALSE,
    compare_metric_value VARCHAR(256),
    compare_sql TEXT,
    result_message VARCHAR(1000),
    executed_sql TEXT,
    error_message VARCHAR(1000),
    started_at TIMESTAMP(3),
    finished_at TIMESTAMP(3),
    duration_ms BIGINT,
    create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_quality_rule_execution_order ON t_yak_ops_quality_rule_execution(execution_id, id);
CREATE INDEX IF NOT EXISTS idx_quality_rule_execution_rule ON t_yak_ops_quality_rule_execution(project_code, rule_id, create_time);
CREATE INDEX IF NOT EXISTS idx_quality_rule_execution_result ON t_yak_ops_quality_rule_execution(project_code, check_result, create_time);
CREATE INDEX IF NOT EXISTS idx_quality_rule_execution_execution_rule ON t_yak_ops_quality_rule_execution(execution_id, rule_id);
CREATE INDEX IF NOT EXISTS idx_quality_rule_execution_handle ON t_yak_ops_quality_rule_execution(project_code, handle_status);

CREATE TABLE IF NOT EXISTS t_yak_ops_quality_issue_handling (
    id BIGSERIAL PRIMARY KEY,
    project_code BIGINT NOT NULL,
    execution_id BIGINT NOT NULL,
    rule_execution_id BIGINT NOT NULL,
    rule_id BIGINT,
    handling_type VARCHAR(30) NOT NULL DEFAULT 'COMMENT',
    feedback_type VARCHAR(30),
    content VARCHAR(2000) NOT NULL,
    handler_name VARCHAR(128) NOT NULL,
    handle_time TIMESTAMP(3) NOT NULL,
    create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_quality_issue_handling_rule ON t_yak_ops_quality_issue_handling(project_code, rule_execution_id);
CREATE INDEX IF NOT EXISTS idx_quality_issue_handling_execution ON t_yak_ops_quality_issue_handling(project_code, execution_id);

-- DataSource V2 and federated metadata
CREATE TABLE IF NOT EXISTS t_yak_ops_datasource_v2 (
    project_code BIGINT NOT NULL,
    source_id BIGINT NOT NULL,
    source_name VARCHAR(128) NOT NULL,
    provider VARCHAR(128) NOT NULL,
    description VARCHAR(1024),
    encrypted_config TEXT NOT NULL,
    enabled BOOLEAN NOT NULL,
    config_version BIGINT NOT NULL,
    created_by VARCHAR(255) NOT NULL,
    created_at BIGINT NOT NULL,
    modified_by VARCHAR(255) NOT NULL,
    modified_at BIGINT NOT NULL,
    PRIMARY KEY (project_code, source_id),
    CONSTRAINT uk_yak_source_v2_name UNIQUE (project_code, source_name)
);

CREATE TABLE IF NOT EXISTS t_yak_ops_meta_object (
    object_id VARCHAR(36) NOT NULL PRIMARY KEY,
    project_code BIGINT NOT NULL,
    source_id BIGINT NOT NULL,
    parent_id VARCHAR(36) NOT NULL,
    object_kind VARCHAR(16) NOT NULL,
    object_name VARCHAR(255) NOT NULL,
    snapshot_json TEXT NOT NULL,
    revision BIGINT NOT NULL,
    stale BOOLEAN NOT NULL,
    modified_at BIGINT NOT NULL,
    CONSTRAINT uk_yak_meta_path UNIQUE (project_code, source_id, parent_id, object_name),
    CONSTRAINT fk_yak_meta_source FOREIGN KEY (project_code, source_id)
        REFERENCES t_yak_ops_datasource_v2 (project_code, source_id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS t_yak_ops_catalog_audit (
    event_id VARCHAR(36) NOT NULL PRIMARY KEY,
    project_code BIGINT NOT NULL,
    source_id BIGINT NOT NULL,
    action_name VARCHAR(48) NOT NULL,
    actor VARCHAR(255) NOT NULL,
    object_path VARCHAR(2048),
    created_at BIGINT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_yak_catalog_audit ON t_yak_ops_catalog_audit(project_code, source_id, created_at);
