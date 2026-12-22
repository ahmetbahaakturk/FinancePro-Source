# Personal budget backup recovery

The personal payments service stores budget backups in the `financepro` schema of the `financepro_personal` database. Use persistent database storage. Keep `FINANCEPRO_BACKUP_KEY` in a separately protected service environment file (mode `0600`). The payments container reads it at startup. All replicas that serve the same backup database must use the same key.

## Reinstalling the Android app

Use the same owner Google account that created the backup. The phone can recover data from the latest successfully uploaded backup while the VPS and its database are available. Android permission grants and Google sign-in are set up again on the new installation.

## Recovering the VPS

1. Preserve a consistent PostgreSQL backup covering the whole `financepro` schema and its data. Include the associated owner authentication database/identity when preparing a complete host disaster recovery. Use the deployment's existing encrypted operator backup mechanism.
2. Include the original budget encryption key in a separately protected recovery location, such as the operator's encrypted secrets vault. Record which service and database the key belongs to. Keep keys and database dumps out of source control, application logs, chat and public storage.
3. Restore the database and owner authentication identity on an isolated replacement host. Restore the corresponding key into the same root-only file, apply the restricted runtime database grants, and start the matching payments image using the restored key.
4. Check `/financepro-api/v1/readyz` and `/financepro-api/v1/healthz` over HTTPS. Verify that a request to the backup service without a bearer token returns 401. Let the owner verify recovery on a separate device or emulator before directing clients to the replacement.

An unrecoverable key or PostgreSQL volume prevents recovery of its encrypted backups. Retain both when moving hosts, rotating credentials, or retiring a database. A backup on this VPS covers phone loss. Host loss requires a separate recoverable copy of the database and key.
