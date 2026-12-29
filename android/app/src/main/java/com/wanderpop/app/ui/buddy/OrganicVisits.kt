package com.wanderpop.app.ui.buddy

import kotlinx.serialization.Serializable

@Serializable
data class PetEncounterRecord(
    val peerUserId: String,
    val peerNickname: String,
    val peerPetName: String,
    val avatarSlot: Int = 0,
    val encounterCount: Int = 1,
    val lastSpot: String = "",
    val lastSummary: String = "",
    val lastMetMillis: Long = 0L,
)

@Serializable
data class PetStrollAnecdote(
    val id: String,
    val text: String,
    val moodLabel: String = "溜达小记",
    val createdAtMillis: Long = 0L,
)

data class LiveEncounterState(
    val active: Boolean = false,
    val background: Boolean = false,
    val targetPetName: String = "",
    val targetNickname: String = "",
    val avatarSlot: Int = 0,
    val spotLabel: String = "",
    val returning: Boolean = false,
    val statusLine: String = "",
    val turns: List<VisitRound> = emptyList(),
)

data class PetFriendUpdate(
    val peerUserId: String,
    val peerNickname: String,
    val peerPetName: String,
    val avatarSlot: Int,
    val message: String,
    val relatedEntry: Entry?,
)

object OrganicVisitFormatter {
    fun warmVibeLabel(card: SupaVisitCard, returning: Boolean): String {
        if (returning || card.distanceLabel == "老友重逢") return "老友重逢"
        val raw = card.matchBadge.trim()
        if (raw.isNotBlank() && !raw.contains("%") && !raw.contains("契合度")) return raw
        val score = card.matchScore
        return when {
            score >= 78 -> "超合拍"
            score >= 60 -> "节奏同频"
            card.distanceLabel.contains("同城") -> "同城偶遇"
            score >= 42 -> "气味相投"
            else -> "顺路偶遇"
        }
    }

    fun organicStoryLead(
        card: SupaVisitCard,
        myPet: String,
        incoming: Boolean,
        returning: Boolean,
    ): String {
        val rawRec = card.recommendation.trim()
        val isRoboticRec =
            rawRec.isBlank() ||
                rawRec.contains("推荐进一步试聊") ||
                rawRec.contains("具体同游安排请本人确认") ||
                rawRec.contains("可以先交流兴趣，仍需核对") ||
                rawRec.contains("暂未确认足够共识")
        if (!isRoboticRec) return rawRec

        val peerPet = if (incoming) card.visitorPetName else card.targetPetName
        val spot = card.spotPlace.ifBlank { card.topic }.take(14)
        val sharedTag = card.tags.firstOrNull { it.isNotBlank() && !it.startsWith("暂无") }.orEmpty()
        return when {
            incoming ->
                if (spot.isNotBlank()) "「$peerPet」顺路来串门，和 $myPet 聊起了「$spot」"
                else "「$peerPet」刚来家里串门，和 $myPet 聊得挺投机"
            returning && spot.isNotBlank() ->
                "$myPet 又碰到老朋友「$peerPet」啦，顺路聊起了「$spot」的新动态"
            returning ->
                "$myPet 在旅途中再次偶遇老朋友「$peerPet」，聊完还念着你"
            spot.isNotBlank() && sharedTag.isNotBlank() ->
                "$myPet 在「$spot」附近碰到「$peerPet」，发现你们「$sharedTag」，顺手帮你打听了一番"
            spot.isNotBlank() ->
                "$myPet 溜达到「$spot」附近偶遇了「$peerPet」，两只小家伙聊得挺开心"
            sharedTag.isNotBlank() ->
                "$myPet 偶遇了「$peerPet」，发现你们「$sharedTag」，回来第一时间告诉你"
            else ->
                "$myPet 刚在外头碰到「$peerPet」，聊了几句觉得你们旅行品味很合得来"
        }
    }

    fun cleanRoundLabel(raw: String, index: Int): String {
        val t = raw.trim()
        return when {
            t.contains("核对旅行节奏") -> "聊节奏"
            t.contains("交流公开地点") -> "聊私藏地"
            t.contains("确认避坑边界") -> "聊避坑"
            t.isNotBlank() -> t.take(8)
            index == 0 -> "初遇"
            else -> "接着聊"
        }
    }

    fun friendlyMismatchAnecdote(myPet: String, reason: String, flags: Map<String, Boolean>): PetStrollAnecdote {
        val noEarly = flags["绝不早起"] == true
        val noCrowd = flags["人挤人"] == true
        val noQueue = flags["排队超过 20 分钟"] == true
        val text =
            when {
                reason.contains("待查看") || reason.contains("明信片") ->
                    "$myPet 探头看了看：上次带回来的明信片还没翻完呢，先看看上面那几位新朋友吧～"
                noEarly ->
                    "$myPet 刚溜达回来：街角碰到一只早上 5 点半就要冲去爬山的卷王小狗，我替你礼貌摆摆手溜啦～"
                noCrowd ->
                    "$myPet 刚在热门景区门口转了一圈，觉得太挤啦，决定换条清静小巷再帮你留意同频搭子～"
                noQueue ->
                    "$myPet 碰到一只愿意为网红店排两小时队的小猫，默默替你绕开了，下次再去慢游街区逛逛！"
                else ->
                    "$myPet 溜达了一圈没撞见特别合拍的新朋友，先回窝歇会儿，晚点换个城市方向再去转转～"
            }
        return PetStrollAnecdote(
            id = "anec_${System.currentTimeMillis()}",
            text = text,
            moodLabel = if (reason.contains("待查看") || reason.contains("明信片")) "青团提醒" else "礼貌溜走",
            createdAtMillis = System.currentTimeMillis(),
        )
    }

    fun buildReturningUpdates(
        records: List<PetEncounterRecord>,
        publicPosts: List<Entry>,
        upcomingCities: Set<String>,
        myPet: String,
    ): List<PetFriendUpdate> {
        if (records.isEmpty() || publicPosts.isEmpty()) return emptyList()
        return records
            .sortedByDescending { it.lastMetMillis }
            .mapNotNull { rec ->
                val peerPosts = publicPosts.filter { it.authorId == rec.peerUserId }
                if (peerPosts.isEmpty()) return@mapNotNull null
                val cityHit = peerPosts.firstOrNull { it.city.cityName() in upcomingCities }
                val pick = cityHit ?: peerPosts.first()
                val msg =
                    if (cityHit != null) {
                        "老朋友「${rec.peerPetName}」的主人正好分享过${pick.city}的「${pick.place}」，$myPet 帮你记下来啦"
                    } else {
                        "之前聊过的「${rec.peerPetName}」最近路过「${pick.place}」，顺手留了一篇新笔记"
                    }
                PetFriendUpdate(
                    peerUserId = rec.peerUserId,
                    peerNickname = rec.peerNickname,
                    peerPetName = rec.peerPetName,
                    avatarSlot = rec.avatarSlot,
                    message = msg,
                    relatedEntry = pick,
                )
            }
            .take(2)
    }
}
