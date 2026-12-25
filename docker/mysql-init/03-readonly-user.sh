#!/bin/bash
# Runs once during the first MySQL container initialization (empty data dir).
# The application connects as analyst_ro, which may only SELECT the demo schema.
mysql --protocol=socket -uroot -p"${MYSQL_ROOT_PASSWORD}" <<SQL
CREATE USER IF NOT EXISTS 'analyst_ro'@'%' IDENTIFIED BY '${APP_DB_PASSWORD}';
ALTER USER 'analyst_ro'@'%' IDENTIFIED BY '${APP_DB_PASSWORD}';
GRANT SELECT ON analytics_demo.* TO 'analyst_ro'@'%';
FLUSH PRIVILEGES;
SQL
