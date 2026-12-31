package com.japt.pocket.v2.data.notice

import com.japt.pocket.v2.core.config.SchoolConfig
import kotlinx.serialization.Serializable

data class NoticeChannel(
    val id: String,
    val name: String,
    val source: String,
    val listUrl: String,
)

/** 官网导航指向的博达公告栏目。就业网不使用博达，单独打开官方入口。 */
val NOTICE_CHANNELS: List<NoticeChannel> = listOf(
    NoticeChannel("school_tzgg", "全校通知", "学校官网", "${SchoolConfig.NOTICE_SITE}/news/tzgg.htm"),
    NoticeChannel("school_jzyw", "福外要闻", "学校官网", "${SchoolConfig.NOTICE_SITE}/news/fwyw_.htm"),
    NoticeChannel("jwc_tzgg", "教务公告", "教务处", "https://www.fzfu.com/jwc/list.jsp?urltype=tree.TreeTempUrl&wbtreeid=1082"),
    NoticeChannel("xgc_tzgg", "学工公告", "学工处", "https://www.fzfu.com/xfzx/index/tzgg.htm"),
)

const val NOTICE_CHANNEL_ALL = "all"
internal const val NOTICE_EMPLOYMENT_SITE = SchoolConfig.EMPLOYMENT_URL

@Serializable
data class NoticeItem(
    val id: String,
    val title: String,
    val url: String,
    val channelId: String,
    val channelName: String,
    val source: String,
    val date: String = "",
    val summary: String = "",
    val pinned: Boolean = false,
) {
    val dateKey: String get() = date.ifBlank { "0000-00-00" }
}

@Serializable
data class NoticeListSnapshot(val items: List<NoticeItem>)

@Serializable
data class ReadNoticeIdsSnapshot(val ids: Set<String>)

data class NoticePage(
    val items: List<NoticeItem> = emptyList(),
    val nextUrl: String = "",
    val totalText: String = "",
) {
    val isEmpty: Boolean get() = items.isEmpty()
}

sealed interface NoticeBlock {
    data class Paragraph(val text: String) : NoticeBlock
    data class Image(val url: String, val alt: String = "") : NoticeBlock
    data class Table(val rows: List<List<String>>) : NoticeBlock
    data class Link(val text: String, val url: String, val attachment: Boolean = false) : NoticeBlock
    data class Unsupported(val label: String) : NoticeBlock
}

data class NoticeDetail(
    val url: String,
    val title: String = "",
    val date: String = "",
    val origin: String = "",
    val blocks: List<NoticeBlock> = emptyList(),
    val diagnostic: String = "",
    /** 非空表示返回的是登录页/错误页/空壳/无正文页面，调用方不得把它当作公告正文展示。 */
    val rejectedReason: String = "",
) {
    val isEmpty: Boolean get() = blocks.isEmpty()
}
