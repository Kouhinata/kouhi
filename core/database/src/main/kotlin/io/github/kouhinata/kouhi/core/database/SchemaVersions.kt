package io.github.kouhinata.kouhi.core.database

/** Schema versions shared by the canonical SQL files and the Room databases. */
public object SchemaVersions {
    public const val MAIN: Int = 1
    public const val MITSUKI: Int = 1
    public const val VAULT: Int = 1
}

internal enum class SchemaBucket(val folder: String, val version: Int) {
    MAIN("main", SchemaVersions.MAIN),
    MITSUKI("mitsuki", SchemaVersions.MITSUKI),
    VAULT("vault", SchemaVersions.VAULT),
}
