BEGIN;
SELECT plan(3);
SELECT has_schema('private', 'private schema exists');
SELECT has_extension('pgcrypto', 'pgcrypto extension installed');
SELECT has_function('private', 'set_updated_at', 'shared updated_at trigger exists');
SELECT * FROM finish();
ROLLBACK;
