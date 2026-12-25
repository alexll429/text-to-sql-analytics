-- Testcontainers-only account. Never reuse this test password outside the disposable container.
CREATE USER IF NOT EXISTS 'analyst_ro'@'%' IDENTIFIED BY 'readonly_test';
ALTER USER 'analyst_ro'@'%' IDENTIFIED BY 'readonly_test';
GRANT SELECT ON analytics_demo.* TO 'analyst_ro'@'%';
FLUSH PRIVILEGES;
