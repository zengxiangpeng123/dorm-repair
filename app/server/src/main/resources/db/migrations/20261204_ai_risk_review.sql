-- Store authorized decisions separately from machine results and claim state.
CREATE TABLE IF NOT EXISTS t_ai_risk_review (
  id CHAR(36) NOT NULL,
  order_no VARCHAR(20) NOT NULL,
  original_level VARCHAR(16) NULL,
  status VARCHAR(12) NOT NULL,
  requested_at DATETIME NOT NULL,
  decided_by VARCHAR(20) NULL,
  reason VARCHAR(300) NULL,
  decided_at DATETIME NULL,
  PRIMARY KEY (id),
  KEY idx_risk_queue (status, requested_at, id),
  KEY idx_risk_order (order_no, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
