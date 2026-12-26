package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.model.PERSONAL_SPACE_ID
import kotlinx.coroutines.flow.Flow

/**
 * 1. `users` — Holds only identity metadata and Root Public Key (never private keys).
 */
@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val userId: String,
    val email: String,
    val publicKey: String,
    val createdAt: Long
)

/**
 * 2. `devices` — Tracks authorized devices linked under a Root Identity.
 */
@Entity(tableName = "devices")
data class DeviceEntity(
    @PrimaryKey val deviceId: String,
    val userId: String,
    val deviceName: String,
    val pushToken: String = "",
    val lastSeenAt: Long = System.currentTimeMillis(),
    val isActive: Boolean = true
)

/**
 * 3. `spaces` — Encrypted room metadata. Server/SQLite cannot read `nameEncrypted`.
 */
@Entity(tableName = "spaces")
data class SpaceEntity(
    @PrimaryKey val spaceId: String,
    val nameEncrypted: String,
    val ownerId: String,
    val keyVersion: Int = 1,
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * 4. `space_members` — Zero-Knowledge ACL with asymmetrically wrapped `encryptedSpaceKey`.
 */
@Entity(
    tableName = "space_members",
    primaryKeys = ["spaceId", "userId"]
)
data class SpaceMemberEntity(
    val spaceId: String,
    val userId: String,
    val role: String,
    val encryptedSpaceKey: String,
    val keyVersion: Int = 1,
    val joinedAt: Long = System.currentTimeMillis(),
    val isRevoked: Boolean = false
)

/**
 * Encrypted at-rest Room entity for notes, tasks, voice transcripts, and timeblocks.
 * Plaintext titles, bodies, tags, and timeboxes NEVER sit in SQLite columns.
 */
@Entity(
    tableName = "encrypted_vault_items",
    indices = [
        Index(value = ["updatedAt"]),
        Index(value = ["spaceId", "updatedAt"])
    ]
)
data class EncryptedItemEntity(
    @PrimaryKey val id: String,
    val spaceId: String = PERSONAL_SPACE_ID,
    val keyVersion: Int = 1,
    val itemType: String,
    val encryptedPayload: String,
    val contentHash: String,
    val updatedAt: Long,
    val isDeleted: Boolean = false
)

@Dao
interface VaultDao {
    @Query("SELECT * FROM encrypted_vault_items WHERE isDeleted = 0 ORDER BY updatedAt DESC")
    fun observeActiveEncryptedItems(): Flow<List<EncryptedItemEntity>>

    @Query("SELECT * FROM encrypted_vault_items WHERE spaceId = :spaceId AND isDeleted = 0")
    suspend fun getActiveItemsBySpace(spaceId: String): List<EncryptedItemEntity>

    @Query("SELECT * FROM encrypted_vault_items WHERE spaceId = :spaceId")
    suspend fun getAllItemsBySpace(spaceId: String): List<EncryptedItemEntity>

    @Query("SELECT * FROM encrypted_vault_items ORDER BY updatedAt DESC")
    suspend fun getAllEncryptedItemsForSync(): List<EncryptedItemEntity>

    @Query("SELECT * FROM encrypted_vault_items WHERE updatedAt > :since ORDER BY updatedAt ASC")
    suspend fun getItemsUpdatedSince(since: Long): List<EncryptedItemEntity>

    @Query("SELECT * FROM encrypted_vault_items WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<String>): List<EncryptedItemEntity>

    @Query("SELECT * FROM encrypted_vault_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): EncryptedItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: EncryptedItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<EncryptedItemEntity>)

    @Query("DELETE FROM encrypted_vault_items")
    suspend fun clearAll()
}

@Dao
interface SpaceHierarchyDao {
    // Users
    @Query("SELECT * FROM users ORDER BY createdAt ASC")
    fun observeUsers(): Flow<List<UserEntity>>

    @Query("SELECT * FROM users WHERE userId = :userId LIMIT 1")
    suspend fun getUserById(userId: String): UserEntity?

    @Query("SELECT * FROM users")
    suspend fun getAllUsers(): List<UserEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUser(user: UserEntity)

    // Devices
    @Query("SELECT * FROM devices WHERE isActive = 1 ORDER BY lastSeenAt DESC")
    fun observeActiveDevices(): Flow<List<DeviceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDevice(device: DeviceEntity)

    @Query("UPDATE devices SET isActive = 0 WHERE deviceId = :deviceId")
    suspend fun revokeDevice(deviceId: String)

    // Spaces
    @Query("SELECT * FROM spaces ORDER BY updatedAt ASC")
    fun observeSpaces(): Flow<List<SpaceEntity>>

    @Query("SELECT * FROM spaces WHERE spaceId = :spaceId LIMIT 1")
    suspend fun getSpaceById(spaceId: String): SpaceEntity?

    @Query("SELECT * FROM spaces")
    suspend fun getAllSpaces(): List<SpaceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSpace(space: SpaceEntity)

    // Space Members (ACL)
    @Query("SELECT * FROM space_members WHERE isRevoked = 0 ORDER BY joinedAt ASC")
    fun observeActiveMembers(): Flow<List<SpaceMemberEntity>>

    @Query("SELECT * FROM space_members WHERE spaceId = :spaceId AND isRevoked = 0 ORDER BY joinedAt ASC")
    suspend fun getActiveMembersForSpace(spaceId: String): List<SpaceMemberEntity>

    @Query("SELECT * FROM space_members WHERE spaceId = :spaceId AND userId = :userId LIMIT 1")
    suspend fun getMembership(spaceId: String, userId: String): SpaceMemberEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMember(member: SpaceMemberEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMembers(members: List<SpaceMemberEntity>)

    @Query("UPDATE space_members SET isRevoked = 1 WHERE spaceId = :spaceId AND userId = :userId")
    suspend fun revokeMember(spaceId: String, userId: String)
}

@Database(
    entities = [
        EncryptedItemEntity::class,
        UserEntity::class,
        DeviceEntity::class,
        SpaceEntity::class,
        SpaceMemberEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class NetNotDatabase : RoomDatabase() {
    abstract fun vaultDao(): VaultDao
    abstract fun spaceHierarchyDao(): SpaceHierarchyDao

    companion object {
        @Volatile
        private var INSTANCE: NetNotDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE encrypted_vault_items ADD COLUMN spaceId TEXT NOT NULL DEFAULT '$PERSONAL_SPACE_ID'")
                db.execSQL("ALTER TABLE encrypted_vault_items ADD COLUMN keyVersion INTEGER NOT NULL DEFAULT 1")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS users (
                        userId TEXT NOT NULL PRIMARY KEY,
                        email TEXT NOT NULL,
                        publicKey TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS devices (
                        deviceId TEXT NOT NULL PRIMARY KEY,
                        userId TEXT NOT NULL,
                        deviceName TEXT NOT NULL,
                        pushToken TEXT NOT NULL,
                        lastSeenAt INTEGER NOT NULL,
                        isActive INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS spaces (
                        spaceId TEXT NOT NULL PRIMARY KEY,
                        nameEncrypted TEXT NOT NULL,
                        ownerId TEXT NOT NULL,
                        keyVersion INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS space_members (
                        spaceId TEXT NOT NULL,
                        userId TEXT NOT NULL,
                        role TEXT NOT NULL,
                        encryptedSpaceKey TEXT NOT NULL,
                        keyVersion INTEGER NOT NULL,
                        joinedAt INTEGER NOT NULL,
                        isRevoked INTEGER NOT NULL,
                        PRIMARY KEY(spaceId, userId)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_encrypted_vault_items_updatedAt` ON `encrypted_vault_items` (`updatedAt`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_encrypted_vault_items_spaceId_updatedAt` ON `encrypted_vault_items` (`spaceId`, `updatedAt`)"
                )
            }
        }

        fun getInstance(context: Context): NetNotDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NetNotDatabase::class.java,
                    "netnot_e2e_vault.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
