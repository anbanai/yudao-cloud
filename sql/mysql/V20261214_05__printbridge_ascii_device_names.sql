-- Normalize every persisted PrintBridge device name to an ASCII-only value.
-- Use the numeric primary key rather than device_code so legacy/custom IDs cannot leak non-ASCII text.
UPDATE `trade_logistics_print_device`
SET `device_name` = CONCAT('PrintStation-', `id`);
