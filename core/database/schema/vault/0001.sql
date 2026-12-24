-- Mitsuki vault metadata · version 1
-- Lives outside the encrypted Mitsuki database (its own small file in the
-- vault folder) so the wrapped database key can be read before unlocking.
-- Holds no library content, titles, history or settings.
-- The PIN and recovery code are stored only as salted hashes plus their
-- AES-GCM wrapped copies of the random database key.

CREATE TABLE vault_state (
    id INTEGER PRIMARY KEY CHECK (id = 1),
    kdf TEXT NOT NULL,
    pin_salt BLOB NOT NULL,
    pin_hash BLOB NOT NULL,
    pin_kdf_params TEXT NOT NULL,
    pin_wrapped_key BLOB NOT NULL,
    pin_wrap_nonce BLOB NOT NULL,
    recovery_salt BLOB NOT NULL,
    recovery_hash BLOB NOT NULL,
    recovery_kdf_params TEXT NOT NULL,
    recovery_wrapped_key BLOB NOT NULL,
    recovery_wrap_nonce BLOB NOT NULL,
    failed_attempts INTEGER NOT NULL DEFAULT 0 CHECK (failed_attempts >= 0),
    lock_until INTEGER,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL
);
