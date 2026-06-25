package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "saved_opportunities")
data class OpportunityEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val query: String,
    val marketGaps: String,
    val growthPotential: String,
    val growthDetails: String,
    val suggestions: String,
    val alagThings: String,
    val rating: Float,
    val timestamp: Long = System.currentTimeMillis()
)
