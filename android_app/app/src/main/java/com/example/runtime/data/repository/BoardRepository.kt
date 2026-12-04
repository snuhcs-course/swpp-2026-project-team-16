package com.example.runtime.data.repository

import com.example.runtime.data.remote.ApiClient
import com.example.runtime.data.remote.ApiService
import com.example.runtime.data.remote.BoardComment
import com.example.runtime.data.remote.BoardPost
import com.example.runtime.data.remote.CommentRequest
import com.example.runtime.data.remote.PostRequest
import com.example.runtime.data.remote.ReportRequest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody

class BoardRepository(private val api: ApiService = ApiClient.api) {

    suspend fun posts(filter: String, query: String?): List<BoardPost> = api.posts(filter, query).data.orEmpty()

    suspend fun post(postId: Int): BoardPost = api.post(postId).requireData()

    suspend fun create(title: String, body: String, anonymous: Boolean, photos: List<ByteArray> = emptyList()): BoardPost =
        if (photos.isEmpty()) {
            api.createPost(PostRequest(title, body, anonymous)).requireData()
        } else {
            val form = postForm(title, body, photos).addFormDataPart("anonymous", anonymous.toString()).build()
            api.createPostWithPhotos(form).requireData()
        }

    suspend fun update(
        postId: Int,
        title: String,
        body: String,
        keptPhotoIds: List<Int>? = null,
        newPhotos: List<ByteArray> = emptyList(),
    ): BoardPost =
        if (keptPhotoIds == null && newPhotos.isEmpty()) {
            api.updatePost(postId, PostRequest(title, body)).requireData()
        } else {
            val form = postForm(title, body, newPhotos)
            keptPhotoIds?.let { form.addFormDataPart("kept_photos", it.joinToString(",")) }
            api.updatePostWithPhotos(postId, form.build()).requireData()
        }

    private fun postForm(title: String, body: String, photos: List<ByteArray>): MultipartBody.Builder =
        MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("title", title)
            .addFormDataPart("body", body)
            .apply {
                photos.forEachIndexed { index, bytes ->
                    addFormDataPart("photos", "photo$index.jpg", bytes.toRequestBody(JPEG))
                }
            }

    suspend fun delete(postId: Int) {
        api.deletePost(postId)
    }

    suspend fun setLiked(postId: Int, liked: Boolean): BoardPost =
        (if (liked) api.likePost(postId) else api.unlikePost(postId)).requireData()

    suspend fun setScrapped(postId: Int, scrapped: Boolean): BoardPost =
        (if (scrapped) api.scrapPost(postId) else api.unscrapPost(postId)).requireData()

    suspend fun reportPost(postId: Int, reason: String): Boolean = api.reportPost(postId, ReportRequest(reason)).requireData().hidden

    suspend fun addComment(postId: Int, body: String, anonymous: Boolean): List<BoardComment> =
        api.addComment(postId, CommentRequest(body, anonymous)).data.orEmpty()

    suspend fun deleteComment(commentId: Int): List<BoardComment> = api.deleteComment(commentId).data.orEmpty()

    suspend fun reportComment(commentId: Int, reason: String): Boolean =
        api.reportComment(commentId, ReportRequest(reason)).requireData().hidden
}

private val JPEG = "image/jpeg".toMediaType()
