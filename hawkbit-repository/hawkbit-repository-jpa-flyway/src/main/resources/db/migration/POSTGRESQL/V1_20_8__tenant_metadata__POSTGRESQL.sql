ALTER TABLE sp_tenant DROP COLUMN deleted_at;
ALTER TABLE sp_tenant DROP COLUMN deleted_by;
ALTER TABLE sp_tenant DROP COLUMN hard_delete_at;
ALTER TABLE sp_tenant RENAME TO sp_tenant_metadata;
