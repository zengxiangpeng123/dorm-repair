-- Add recoverable task leases to an existing installation.
SET @lease_ddl = IF(EXISTS (SELECT 1 FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 't_ai_review_task' AND COLUMN_NAME = 'claim_token'),
  'DO 0', 'ALTER TABLE t_ai_review_task ADD COLUMN claim_token CHAR(36) NULL');
PREPARE lease_stmt FROM @lease_ddl;
EXECUTE lease_stmt;
DEALLOCATE PREPARE lease_stmt;

SET @lease_ddl = IF(EXISTS (SELECT 1 FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 't_ai_review_task' AND COLUMN_NAME = 'lease_until_ms'),
  'DO 0', 'ALTER TABLE t_ai_review_task ADD COLUMN lease_until_ms BIGINT NULL');
PREPARE lease_stmt FROM @lease_ddl;
EXECUTE lease_stmt;
DEALLOCATE PREPARE lease_stmt;

SET @lease_ddl = IF(EXISTS (SELECT 1 FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 't_ai_review_task' AND INDEX_NAME = 'idx_ai_review_lease'),
  'DO 0', 'ALTER TABLE t_ai_review_task ADD INDEX idx_ai_review_lease (status, lease_until_ms)');
PREPARE lease_stmt FROM @lease_ddl;
EXECUTE lease_stmt;
DEALLOCATE PREPARE lease_stmt;
