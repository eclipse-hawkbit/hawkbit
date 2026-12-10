ALTER TABLE sp_tenant DROP COLUMN deleted_at;
ALTER TABLE sp_tenant DROP COLUMN deleted_by;
ALTER TABLE sp_tenant DROP COLUMN hard_delete_at;
ALTER TABLE sp_tenant RENAME TO sp_tenant_metadata;

ALTER TABLE sp_tenant_metadata RENAME INDEX uk_tenant TO uk_tenant_metadata;
ALTER TABLE sp_tenant_metadata RENAME INDEX sp_idx_tenant_prim TO sp_idx_tenant_metadata_prim;
ALTER TABLE sp_tenant_metadata DROP FOREIGN KEY fk_tenant_default_ds_type;
ALTER TABLE sp_tenant_metadata RENAME INDEX fk_tenant_default_ds_type TO fk_tenant_metadata_default_ds_type;
ALTER TABLE sp_tenant_metadata
    ADD CONSTRAINT fk_tenant_metadata_default_ds_type FOREIGN KEY (default_ds_type) REFERENCES sp_distribution_set_type (id);
