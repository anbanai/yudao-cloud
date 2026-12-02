#!/usr/bin/env bash
# Usage: bash scripts/member/repair-youzan-claim-schema.sh check|apply [mysql connection options] database
# Pause member imports and asset claims before apply. Use the member service's database.
set -euo pipefail
mode=${1:-}
case "$mode" in check|apply) shift ;; *) echo "Usage: $0 check|apply [mysql options] database" >&2; exit 2 ;; esac
cd "$(dirname "$0")/../.."
db=(mysql "$@" --batch --skip-column-names)
query() { "${db[@]}" -e "$1"; }
die() { echo "$1" >&2; exit 1; }
missing=0
install() {
    echo "Missing migration: $1"
    missing=1
    if [[ $mode == apply ]]; then "${db[@]}" < "$1"; fi
}
column_count() {
    query "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='$1' AND column_name IN ($2)"
}
schema=$(query 'SELECT DATABASE()')
[[ -n "$schema" && "$schema" != NULL ]] || die 'Select the member service database.'
echo "Database: $schema"
[[ $(query "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name IN ('member_youzan_point_snapshot','member_point_record','member_user')") == 3 ]] || die 'Missing member base tables. Check the selected database.'
receipts=$(column_count member_youzan_point_snapshot "'claimed_user_id','claimed_at'")
constraint_count=$(query "SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema=DATABASE() AND table_name='member_youzan_point_snapshot' AND constraint_name='chk_youzan_claim_receipt' AND constraint_type='CHECK'")
case "$receipts:$constraint_count" in
    0:0)
        [[ $(query 'SELECT COUNT(*) FROM member_youzan_point_snapshot WHERE restore_status IS NULL OR restore_status <> 0') == 0 ]] || die 'Historical claims without receipts require reconciliation.'
        install sql/mysql/cmp172/01-youzan-claim-receipt.sql ;;
    2:1) ;;
    *) die 'Partial claim receipt schema. Inspect SHOW CREATE TABLE member_youzan_point_snapshot.' ;;
esac
if [[ $(column_count member_youzan_point_snapshot "'claimed_upgrade_name'") == 0 ]]; then
    install sql/mysql/V20261202_01__member_youzan_claim_upgrade_name.sql
fi
if [[ $(column_count member_user "'recovered_floor_level_id'") == 0 ]]; then
    install sql/mysql/cmp158/02-member-recovery-floor.sql
fi
source_col=$(column_count member_point_record "'youzan_recovery_source'")
source_index=$(query "SELECT COALESCE(GROUP_CONCAT(column_name ORDER BY seq_in_index),'') FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='member_point_record' AND index_name='uk_youzan_recovery_source' AND non_unique=0")
case "$source_col:$source_index" in
    0:) install sql/mysql/cmp172/02-youzan-recovery-source.sql ;;
    1:tenant_id,youzan_recovery_source) ;;
    *) die 'Partial point receipt schema. Inspect SHOW CREATE TABLE member_point_record.' ;;
esac
if [[ $mode == check && $missing == 1 ]]; then exit 3; fi
echo 'Claim receipt, level floor and point-source migration checks passed.'
