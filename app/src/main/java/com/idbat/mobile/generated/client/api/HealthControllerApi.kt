package com.idbat.mobile.generated.client.api

import org.openapitools.client.infrastructure.CollectionFormats.*
import retrofit2.http.*
import retrofit2.Response
import okhttp3.RequestBody
import com.squareup.moshi.Json


interface HealthControllerApi {
    /**
     * GET health
     * 
     * 
     * Responses:
     *  - 200: OK
     *
     * @return [kotlin.Boolean]
     */
    @GET("health")
    suspend fun getHealth(): Response<kotlin.Boolean>

}
