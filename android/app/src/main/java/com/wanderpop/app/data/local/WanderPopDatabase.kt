package com.wanderpop.app.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "trips")
data class TripEntity(
    @PrimaryKey val id: String,
    val title: String,
    val cityName: String,
    val coverEmoji: String,
    val daysCount: Int,
    val styleTag: String,
    val inviteCode: String,
    val isPublic: Boolean,
    val forkedFromAuthor: String?,
    val likeCount: Int,
    val isLiked: Boolean,
    val forkCount: Int,
    val membersJson: String,
    val createdAt: Long
)

@Entity(tableName = "trip_events")
data class TripEventEntity(
    @PrimaryKey val id: String,
    val tripId: String,
    val dayIndex: Int,
    val orderIndex: Int,
    val eventType: String,
    val poiId: String,
    val title: String,
    val address: String,
    val lat: Double,
    val lng: Double,
    val startTime: String,
    val durationMin: Int,
    val note: String,
    val proposedBy: String
)

@Entity(tableName = "candidate_pois")
data class CandidatePoiEntity(
    @PrimaryKey val id: String,
    val tripId: String,
    val poiId: String,
    val name: String,
    val eventType: String,
    val lat: Double,
    val lng: Double,
    val proposedBy: String,
    val proposedEmoji: String,
    val reason: String,
    val upVotes: Int,
    val maybeVotes: Int,
    val downVotes: Int,
    val myVote: String?,
    val scheduledDay: Int?
)

@Entity(tableName = "trip_comments")
data class TripCommentEntity(
    @PrimaryKey val id: String,
    val tripId: String,
    val targetEventId: String?,
    val authorName: String,
    val authorEmoji: String,
    val content: String,
    val timeText: String,
    val createdAt: Long
)

@Entity(tableName = "checklist_items")
data class ChecklistItemEntity(
    @PrimaryKey val id: String,
    val tripId: String,
    val category: String,
    val title: String,
    val assigneeName: String,
    val assigneeEmoji: String,
    val isChecked: Boolean
)

@Entity(tableName = "trip_expenses")
data class TripExpenseEntity(
    @PrimaryKey val id: String,
    val tripId: String,
    val title: String,
    val category: String,
    val amount: Double,
    val currency: String,
    val amountCny: Double,
    val payerName: String,
    val participantsCsv: String,
    val createdAt: Long
)

@Entity(tableName = "route_cache")
data class RouteCacheEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val originPoiId: String,
    val destPoiId: String,
    val travelType: Int,
    val distanceMeters: Int,
    val durationSeconds: Int,
    val polylineJson: String,
    val updateTime: Long
)

@Entity(tableName = "ai_added_places")
data class AiAddedPlaceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val journeyId: String,
    val messageUuid: String,
    val placeId: String
)

@Dao
interface TripDao {
    @Query("SELECT * FROM trips ORDER BY createdAt DESC")
    fun observeTrips(): Flow<List<TripEntity>>

    @Query("SELECT * FROM trips WHERE id = :tripId")
    fun observeTrip(tripId: String): Flow<TripEntity?>

    @Query("SELECT * FROM trips WHERE id = :tripId")
    suspend fun getTripById(tripId: String): TripEntity?

    @Query("SELECT COUNT(*) FROM trips")
    suspend fun countTrips(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrip(trip: TripEntity)

    @Query("DELETE FROM trips WHERE id = :tripId")
    suspend fun deleteTrip(tripId: String)

    @Query("UPDATE trips SET isPublic = :isPublic WHERE id = :tripId")
    suspend fun updatePublic(tripId: String, isPublic: Boolean)

    @Query("UPDATE trips SET daysCount = :daysCount WHERE id = :tripId")
    suspend fun updateDaysCount(tripId: String, daysCount: Int)

    @Query("UPDATE trips SET title = :title WHERE id = :tripId")
    suspend fun updateTitle(tripId: String, title: String)

    @Query("UPDATE trips SET membersJson = :membersJson WHERE id = :tripId")
    suspend fun updateMembers(tripId: String, membersJson: String)

    @Query("SELECT * FROM trip_events WHERE tripId = :tripId ORDER BY dayIndex ASC, orderIndex ASC")
    fun observeEvents(tripId: String): Flow<List<TripEventEntity>>

    @Query("SELECT * FROM trip_events WHERE tripId = :tripId AND dayIndex = :dayIndex ORDER BY orderIndex ASC")
    suspend fun getEventsForDay(tripId: String, dayIndex: Int): List<TripEventEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEvents(events: List<TripEventEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEvent(event: TripEventEntity)

    @Query("DELETE FROM trip_events WHERE id = :eventId")
    suspend fun deleteEvent(eventId: String)

    @Query("DELETE FROM trip_events WHERE tripId = :tripId")
    suspend fun deleteEventsByTrip(tripId: String)

    @Query("SELECT * FROM candidate_pois WHERE tripId = :tripId ORDER BY upVotes DESC")
    fun observeCandidates(tripId: String): Flow<List<CandidatePoiEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCandidates(list: List<CandidatePoiEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCandidate(item: CandidatePoiEntity)

    @Query("SELECT * FROM trip_comments WHERE tripId = :tripId ORDER BY createdAt DESC")
    fun observeComments(tripId: String): Flow<List<TripCommentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertComments(list: List<TripCommentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertComment(comment: TripCommentEntity)

    @Query("SELECT * FROM checklist_items WHERE tripId = :tripId ORDER BY category ASC, id ASC")
    fun observeChecklist(tripId: String): Flow<List<ChecklistItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChecklist(items: List<ChecklistItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChecklistItem(item: ChecklistItemEntity)

    @Query("DELETE FROM checklist_items WHERE id = :itemId")
    suspend fun deleteChecklistItem(itemId: String)

    @Query("SELECT * FROM trip_expenses WHERE tripId = :tripId ORDER BY createdAt DESC")
    fun observeExpenses(tripId: String): Flow<List<TripExpenseEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExpenses(items: List<TripExpenseEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExpense(item: TripExpenseEntity)

    @Query("DELETE FROM trip_expenses WHERE id = :expenseId")
    suspend fun deleteExpense(expenseId: String)

    @Query("SELECT * FROM route_cache WHERE originPoiId = :originId AND destPoiId = :destId AND travelType = :travelType LIMIT 1")
    suspend fun findRoute(originId: String, destId: String, travelType: Int): RouteCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRoute(route: RouteCacheEntity)

    @Query("SELECT * FROM ai_added_places")
    fun observeAiAddedPlaces(): Flow<List<AiAddedPlaceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAiAddedPlace(entry: AiAddedPlaceEntity)
}

@Database(
    entities = [
        TripEntity::class,
        TripEventEntity::class,
        CandidatePoiEntity::class,
        TripCommentEntity::class,
        ChecklistItemEntity::class,
        TripExpenseEntity::class,
        RouteCacheEntity::class,
        AiAddedPlaceEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class WanderPopDatabase : RoomDatabase() {
    abstract fun tripDao(): TripDao

    companion object {
        fun build(context: Context): WanderPopDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                WanderPopDatabase::class.java,
                "wanderpop.db"
            ).fallbackToDestructiveMigration().build()
    }
}
