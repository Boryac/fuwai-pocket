package com.japt.pocket.v2.domain.auth

enum class AuthKind(
    val displayName: String,
    val shortLabel: String,
    val scopeNote: String,
) {
    CAS(
        displayName = "统一身份认证",
        shortLabel = "校园门户",
        scopeNote = "校园速览 · 一卡通 · 图书 · 请假",
    ),
    ZF(
        displayName = "正方教务系统",
        shortLabel = "教务系统",
        scopeNote = "课表同步 · 成绩 · 空闲教室",
    ),
}
