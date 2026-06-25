package com.example.data

import kotlinx.coroutines.flow.Flow

class OpportunityRepository(private val opportunityDao: OpportunityDao) {
    val allOpportunities: Flow<List<OpportunityEntity>> = opportunityDao.getAll()

    suspend fun insert(opportunity: OpportunityEntity) {
        opportunityDao.insert(opportunity)
    }

    suspend fun deleteById(id: Int) {
        opportunityDao.deleteById(id)
    }

    suspend fun getByQuery(query: String): OpportunityEntity? {
        return opportunityDao.getByQuery(query)
    }
}
