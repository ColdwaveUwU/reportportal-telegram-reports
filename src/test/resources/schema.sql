CREATE EXTENSION IF NOT EXISTS ltree;
CREATE TYPE status_enum AS ENUM ('CANCELLED', 'FAILED', 'INTERRUPTED', 'IN_PROGRESS', 'PASSED', 'RESETED', 'SKIPPED', 'STOPPED', 'INFO', 'WARN');
CREATE TYPE launch_mode_enum AS ENUM ('DEFAULT', 'DEBUG');
CREATE TABLE launch (
  id BIGINT PRIMARY KEY, project_id BIGINT NOT NULL, name VARCHAR(256) NOT NULL, number INTEGER NOT NULL,
  start_time TIMESTAMP NOT NULL, mode launch_mode_enum NOT NULL, status status_enum NOT NULL);
CREATE TABLE test_item (
  item_id BIGSERIAL PRIMARY KEY, name VARCHAR(1024), unique_id VARCHAR(1024), path LTREE,
  has_children BOOLEAN DEFAULT FALSE, has_stats BOOLEAN DEFAULT TRUE, launch_id BIGINT REFERENCES launch (id));
CREATE TABLE test_item_results (
  result_id BIGINT PRIMARY KEY REFERENCES test_item (item_id), status status_enum NOT NULL);
CREATE TABLE item_attribute (
  id BIGSERIAL PRIMARY KEY, key VARCHAR, value VARCHAR NOT NULL, launch_id BIGINT REFERENCES launch (id));
CREATE TYPE issue_group_enum AS ENUM ('PRODUCT_BUG', 'AUTOMATION_BUG', 'SYSTEM_ISSUE', 'TO_INVESTIGATE', 'NO_DEFECT');
CREATE TABLE issue_group (issue_group_id SMALLINT PRIMARY KEY, issue_group issue_group_enum NOT NULL);
CREATE TABLE issue_type (id BIGINT PRIMARY KEY, issue_group_id SMALLINT REFERENCES issue_group (issue_group_id));
CREATE TABLE issue (
  issue_id BIGINT PRIMARY KEY REFERENCES test_item_results (result_id), issue_type BIGINT REFERENCES issue_type (id),
  auto_analyzed BOOLEAN DEFAULT FALSE, ignore_analyzer BOOLEAN DEFAULT FALSE);
INSERT INTO issue_group VALUES (1, 'TO_INVESTIGATE'), (2, 'PRODUCT_BUG');
INSERT INTO issue_type VALUES (1, 1), (2, 2);
