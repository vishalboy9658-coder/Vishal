package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.api.GenerateContentRequest
import com.example.api.GenerationConfig
import com.example.api.Content
import com.example.api.Part
import com.example.api.MarketGapReport
import com.example.api.RetrofitClient
import com.example.data.OpportunityDatabase
import com.example.data.OpportunityEntity
import com.example.data.OpportunityRepository
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GapFinderViewModel(application: Application) : AndroidViewModel(application) {

    private val db = OpportunityDatabase.getDatabase(application)
    private val repository = OpportunityRepository(db.opportunityDao())

    val savedOpportunities: StateFlow<List<OpportunityEntity>> = repository.allOpportunities
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading = _isLoading.asStateFlow()

    private val _currentReport = MutableStateFlow<MarketGapReport?>(null)
    val currentReport = _currentReport.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage = _errorMessage.asStateFlow()

    private val _selectedTab = MutableStateFlow(0) // 0 for Finder, 1 for Saved Gaps
    val selectedTab = _selectedTab.asStateFlow()

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectTab(tab: Int) {
        _selectedTab.value = tab
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun searchOpportunity(query: String) {
        if (query.isBlank()) return
        _searchQuery.value = query
        _isLoading.value = true
        _errorMessage.value = null
        _currentReport.value = null

        viewModelScope.launch {
            try {
                // Check local cache first
                val existing = withContext(Dispatchers.IO) {
                    repository.getByQuery(query.lowercase().trim())
                }
                if (existing != null) {
                    // Map entity back to report
                    val report = MarketGapReport(
                        domain = existing.query,
                        growthPotentialScore = (existing.rating * 10).toInt().coerceIn(1, 100),
                        growthDetails = existing.growthDetails,
                        marketGaps = existing.marketGaps.split("||"),
                        startingSuggestions = existing.suggestions.split("||"),
                        alagThings = existing.alagThings.split("||")
                    )
                    _currentReport.value = report
                    _isLoading.value = false
                    return@launch
                }

                // If not in cache, fetch from Gemini API
                val apiKey = BuildConfig.GEMINI_API_KEY
                if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
                    _errorMessage.value = "Gemini API Key is missing. Please set it in the Secrets Panel in AI Studio."
                    _isLoading.value = false
                    return@launch
                }

                val prompt = """
                    You are an expert venture capitalist, market analyst, and entrepreneur strategist.
                    Analyze the domain of '$query' to identify high-potential business opportunities and major market gaps.
                    You MUST return ONLY a JSON object matching this schema exactly. Do not include markdown markers like ```json ... ```. Do not add any text before or after the JSON.
                    
                    Schema:
                    {
                      "domain": "$query",
                      "growthPotentialScore": [integer value between 1 and 100 indicating future growth scale],
                      "growthDetails": "[comprehensive details about growth potential, expected CAGR percentage, projected market size, timeline, and industry drivers]",
                      "marketGaps": [
                        "[detailed description of market gap 1: an unmet customer pain point, unserved niche, or service failure]",
                        "[detailed description of market gap 2]",
                        "[detailed description of market gap 3]"
                      ],
                      "startingSuggestions": [
                        "[actionable, step-by-step startup tip 1: low cost, fast launch strategy]",
                        "[actionable startup tip 2]",
                        "[actionable startup tip 3]",
                        "[actionable startup tip 4]"
                      ],
                      "alagThings": [
                        "[Alag Thing 1: A highly unconventional, creative alternative angle, out-of-the-box side pivot, or secret strategy to stand out]",
                        "[Alag Thing 2]",
                        "[Alag Thing 3]"
                      ]
                    }
                """.trimIndent()

                val request = GenerateContentRequest(
                    contents = listOf(
                        Content(parts = listOf(Part(text = prompt)))
                    ),
                    generationConfig = GenerationConfig(
                        responseMimeType = "application/json",
                        temperature = 0.7f
                    )
                )

                val response = withContext(Dispatchers.IO) {
                    RetrofitClient.service.generateContent(apiKey, request)
                }

                val rawText = response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text
                if (rawText != null) {
                    val cleanedJson = cleanJsonString(rawText)
                    val reportAdapter = RetrofitClient.moshiParser.adapter(MarketGapReport::class.java)
                    val report = withContext(Dispatchers.Default) {
                        reportAdapter.fromJson(cleanedJson)
                    }
                    if (report != null) {
                        _currentReport.value = report
                    } else {
                        _errorMessage.value = "Failed to parse the analysis report. Please try again."
                    }
                } else {
                    _errorMessage.value = "No response from opportunity finder service."
                }

            } catch (e: Exception) {
                _errorMessage.value = "Error searching: ${e.localizedMessage ?: "Unknown error"}"
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun saveReport(report: MarketGapReport) {
        viewModelScope.launch(Dispatchers.IO) {
            val entity = OpportunityEntity(
                query = report.domain.lowercase().trim(),
                marketGaps = report.marketGaps.joinToString("||"),
                growthPotential = "${report.growthPotentialScore}%",
                growthDetails = report.growthDetails,
                suggestions = report.startingSuggestions.joinToString("||"),
                alagThings = report.alagThings.joinToString("||"),
                rating = report.growthPotentialScore / 10f
            )
            repository.insert(entity)
        }
    }

    fun deleteOpportunity(id: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteById(id)
        }
    }

    private fun cleanJsonString(raw: String): String {
        var cleaned = raw.trim()
        if (cleaned.startsWith("```json")) {
            cleaned = cleaned.substringAfter("```json")
        } else if (cleaned.startsWith("```")) {
            cleaned = cleaned.substringAfter("```")
        }
        if (cleaned.endsWith("```")) {
            cleaned = cleaned.substringBeforeLast("```")
        }
        return cleaned.trim()
    }
}
