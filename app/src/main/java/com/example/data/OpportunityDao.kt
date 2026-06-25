package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface OpportunityDao {
    @Query("SELECT * FROM saved_opportunities ORDER BY timestamp DESC")
    fun getAll(): Flow<List<OpportunityEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(opportunity: OpportunityEntity)

    @Query("DELETE FROM saved_opportunities WHERE id = :id")
    suspend fun deleteById(id: Int)

    @Query("SELECT * FROM saved_opportunities WHERE query = :query LIMIT 1")
    suspend fun getByQuery(query: String): OpportunityEntity?
}
