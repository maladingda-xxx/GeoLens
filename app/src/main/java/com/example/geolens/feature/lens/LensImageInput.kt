package com.example.geolens.feature.lens

import android.net.Uri
import com.example.geolens.data.ai.MockFixture
import com.example.geolens.data.media.DraftImageStore
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RecordId
import java.io.File

interface LensImageInput {
    suspend fun import(uri: Uri): Outcome<RecordId>
    suspend fun camera(file: File): Outcome<RecordId>
    suspend fun sample(fixture: MockFixture): Outcome<RecordId>
}

class StoreLensImageInput(private val store: DraftImageStore) : LensImageInput {
    override suspend fun import(uri: Uri) = store.importUri(uri)
    override suspend fun camera(file: File): Outcome<RecordId> {
        val result = store.importFile(file)
        store.discardCameraTempFile(file)
        return result
    }
    override suspend fun sample(fixture: MockFixture) = store.importAsset(fixture.asset)
}
