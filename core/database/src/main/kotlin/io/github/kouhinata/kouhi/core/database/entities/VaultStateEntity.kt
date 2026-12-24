package io.github.kouhinata.kouhi.core.database.entities

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity(tableName = "vault_state")
data class VaultStateEntity(
    @PrimaryKey val id: Long,
    val kdf: String,
    @ColumnInfo(name = "pin_salt") val pinSalt: ByteArray,
    @ColumnInfo(name = "pin_hash") val pinHash: ByteArray,
    @ColumnInfo(name = "pin_kdf_params") val pinKdfParams: String,
    @ColumnInfo(name = "pin_wrapped_key") val pinWrappedKey: ByteArray,
    @ColumnInfo(name = "pin_wrap_nonce") val pinWrapNonce: ByteArray,
    @ColumnInfo(name = "recovery_salt") val recoverySalt: ByteArray,
    @ColumnInfo(name = "recovery_hash") val recoveryHash: ByteArray,
    @ColumnInfo(name = "recovery_kdf_params") val recoveryKdfParams: String,
    @ColumnInfo(name = "recovery_wrapped_key") val recoveryWrappedKey: ByteArray,
    @ColumnInfo(name = "recovery_wrap_nonce") val recoveryWrapNonce: ByteArray,
    @ColumnInfo(name = "failed_attempts", defaultValue = "0") val failedAttempts: Int,
    @ColumnInfo(name = "lock_until") val lockUntil: Long?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)
