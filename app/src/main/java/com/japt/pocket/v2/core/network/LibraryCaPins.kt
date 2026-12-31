package com.japt.pocket.v2.core.network

/**
 * 图书馆证书链内置锚点。
 * 福外口袋 Phase 1 已移除原校（JAPT）证书锚点，默认交由系统信任链校验；
 * 若后续实测发现福外图书馆服务器缺失中间证书，再按真实证书补充。
 */
internal object LibraryCaPins {
    val all: List<String> get() = emptyList()
}
