package com.pokescan.ai.di

import com.google.gson.Gson
import com.pokescan.ai.BuildConfig
import com.pokescan.ai.ai.*
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit.SECONDS
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton fun gson() = Gson()

    @Provides @Singleton
    fun network() = OkHttpClient.Builder()
        .callTimeout(28, SECONDS)
        .connectTimeout(5, SECONDS)
        .readTimeout(25, SECONDS)
        .writeTimeout(15, SECONDS)
        .retryOnConnectionFailure(false)
        .followRedirects(false)
        .build()

    private fun retrofit(base: String, http: OkHttpClient, gson: Gson) =
        Retrofit.Builder().baseUrl(base).client(http)
            .addConverterFactory(GsonConverterFactory.create(gson)).build()

    @Provides @Singleton
    fun gemini(http: OkHttpClient, gson: Gson): GeminiClient =
        retrofit("https://generativelanguage.googleapis.com/", http, gson).create(GeminiClient::class.java)

    @Provides @Singleton
    fun openAi(http: OkHttpClient, gson: Gson): OpenAiClient =
        retrofit("https://api.openai.com/", http, gson).create(OpenAiClient::class.java)

    @Provides @Singleton
    fun backend(http: OkHttpClient, gson: Gson): BackendClient {
        val client = http.newBuilder()
            .callTimeout(60, SECONDS)
            .connectTimeout(15, SECONDS)
            .readTimeout(55, SECONDS)
            .writeTimeout(20, SECONDS)
            .build()
        val base = BuildConfig.BACKEND_URL.ifBlank { "http://127.0.0.1/" }
        return retrofit(base, client, gson).create(BackendClient::class.java)
    }
}
