package com.example.runtime.data.repository

import com.example.runtime.data.remote.ApiClient
import com.example.runtime.data.remote.AnonymousBlock
import com.example.runtime.data.remote.ApiService
import com.example.runtime.data.remote.BlockState
import com.example.runtime.data.remote.BlockedUser
import com.example.runtime.data.remote.FollowState
import com.example.runtime.data.remote.FollowUser
import com.example.runtime.data.remote.UserProfile
import java.time.ZoneId

class SocialRepository(private val api: ApiService = ApiClient.api) {

    suspend fun profile(username: String, timeZone: String = ZoneId.systemDefault().id): UserProfile =
        api.userProfile(username, timeZone).requireData()

    suspend fun follow(username: String): FollowState = api.follow(username).requireData()

    suspend fun unfollow(username: String): FollowState = api.unfollow(username).requireData()

    suspend fun block(username: String): BlockState = api.block(username).requireData()

    suspend fun unblock(username: String): BlockState = api.unblock(username).requireData()

    suspend fun blockedUsers(): List<BlockedUser> = api.blockedUsers().data.orEmpty()

    suspend fun anonymousBlocks(): List<AnonymousBlock> = api.anonymousBlocks().data.orEmpty()

    suspend fun unblockAnonymous(blockId: Int): List<AnonymousBlock> = api.unblockAnonymous(blockId).data.orEmpty()

    suspend fun blockPostAuthor(postId: Int) {
        api.blockPostAuthor(postId)
    }

    suspend fun blockCommentAuthor(commentId: Int) {
        api.blockCommentAuthor(commentId)
    }

    suspend fun followers(username: String): List<FollowUser> = api.followers(username).data.orEmpty()

    suspend fun following(username: String): List<FollowUser> = api.following(username).data.orEmpty()

    suspend fun avatar(url: String): ByteArray = api.download(url).use { it.bytes() }
}
