ALTER TABLE sp_tenant DROP COLUMN deleted_at;
ALTER TABLE sp_tenant DROP COLUMN deleted_by;
ALTER TABLE sp_tenant DROP COLUMN hard_delete_at;
ALTER TABLE sp_tenant RENAME TO sp_tenant_metadata;

ALTER INDEX uk_tenant RENAME TO uk_tenant_metadata;
ALTER INDEX sp_idx_tenant_prim RENAME TO sp_idx_tenant_metadata_prim;
ALTER TABLE sp_tenant_metadata RENAME CONSTRAINT fk_tenant_default_ds_type TO fk_tenant_metadata_default_ds_type;
