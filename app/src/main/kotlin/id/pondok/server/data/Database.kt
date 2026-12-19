package id.pondok.server.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

/** AppSettings and RuntimeConfig live in DataStore (see SettingsStore). */
@Entity data class ServiceState(@PrimaryKey val kind: String, val desired: Boolean, val status: String = "STOPPED")
@Entity data class Worker(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val directory: String,
    val command: String,
    /** KEY=VALUE lines. Never store tokens here; use SecretStore. */
    val environment: String = "",
    val autoRestart: Boolean = true,
    val startOnBoot: Boolean = false,
    val desired: Boolean = false,
    val status: String = "STOPPED",
    val logPath: String = "",
)
@Entity data class WorkerLog(@PrimaryKey(autoGenerate = true) val id: Long = 0, val workerId: Long, val time: Long, val event: String)
@Entity data class Schedule(@PrimaryKey val workerId: Long, val wakeMinute: Int, val sleepMinute: Int, val enabled: Boolean = true)
@Entity data class Backup(@PrimaryKey val fileName: String, val createdAt: Long, val bytes: Long)
@Entity data class BotProfile(@PrimaryKey val type: String, val workerId: Long)
@Entity data class Project(@PrimaryKey val name: String, val port: Int, val enabled: Boolean = true)
@Entity data class PackageState(@PrimaryKey val preset: String, val version: String = "", val status: String = "")
@Entity data class AuditEvent(@PrimaryKey(autoGenerate = true) val id: Long = 0, val time: Long, val action: String)

@Dao
interface PondokDao {
    @Query("SELECT * FROM Worker ORDER BY name") fun workers(): Flow<List<Worker>>
    @Query("SELECT * FROM Worker ORDER BY name") suspend fun allWorkers(): List<Worker>
    @Query("SELECT * FROM Worker WHERE id = :id") suspend fun worker(id: Long): Worker?
    @Upsert suspend fun save(worker: Worker): Long
    @Query("DELETE FROM Worker WHERE id = :id") suspend fun deleteWorker(id: Long)
    @Query("UPDATE Worker SET status = :status WHERE id = :id") suspend fun workerStatus(id: Long, status: String)
    @Query("UPDATE Worker SET desired = :desired WHERE id = :id") suspend fun workerDesired(id: Long, desired: Boolean)
    @Query("SELECT * FROM ServiceState") fun services(): Flow<List<ServiceState>>
    @Query("SELECT * FROM ServiceState") suspend fun allServices(): List<ServiceState>
    @Upsert suspend fun save(state: ServiceState)
    @Insert suspend fun log(entry: WorkerLog)
    @Query("SELECT * FROM Schedule") fun schedules(): Flow<List<Schedule>>
    @Query("SELECT * FROM Schedule") suspend fun allSchedules(): List<Schedule>
    @Upsert suspend fun save(schedule: Schedule)
    @Query("DELETE FROM Schedule WHERE workerId = :workerId") suspend fun deleteSchedule(workerId: Long)
    @Upsert suspend fun save(backup: Backup)
    @Upsert suspend fun save(profile: BotProfile)
    @Query("SELECT * FROM BotProfile") fun bots(): Flow<List<BotProfile>>
    @Query("SELECT * FROM Project ORDER BY name") fun projects(): Flow<List<Project>>
    @Upsert suspend fun save(project: Project)
    @Query("DELETE FROM Project WHERE name = :name") suspend fun deleteProject(name: String)
    @Query("SELECT * FROM PackageState") fun packages(): Flow<List<PackageState>>
    @Upsert suspend fun save(state: PackageState)
    @Insert suspend fun audit(event: AuditEvent)
    @Query("SELECT * FROM AuditEvent ORDER BY id DESC LIMIT 100") fun auditTrail(): Flow<List<AuditEvent>>
}

@Database(
    entities = [ServiceState::class, Worker::class, WorkerLog::class, Schedule::class, Backup::class,
        BotProfile::class, Project::class, PackageState::class, AuditEvent::class],
    version = 1, exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): PondokDao
    companion object {
        fun create(context: Context) = Room.databaseBuilder(context, AppDatabase::class.java, "pondok.db").build()
    }
}
