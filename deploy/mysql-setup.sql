-- SmartGeo: local MySQL setup (run once in MySQL Workbench, connected as root)
-- The tables are created automatically by the server at its first start.
CREATE DATABASE IF NOT EXISTS smartgeo CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER IF NOT EXISTS 'smartgeo'@'localhost' IDENTIFIED BY 'smartgeo';
GRANT ALL PRIVILEGES ON smartgeo.* TO 'smartgeo'@'localhost';
FLUSH PRIVILEGES;
