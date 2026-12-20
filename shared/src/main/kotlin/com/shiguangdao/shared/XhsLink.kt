package com.shiguangdao.shared

/**
 * 小红书短链识别（T1.2.2，技术文档 4.2）。
 *
 * 复制出来的文字是「标题 + 短链 + 固定引导语」；短链路径 2025-06 从 /a/ 变为 /m/，
 * 2025-07-28 起去掉 http:// 前缀，另有 xhslink.cn 域名、/o/ 路径（尚未核实）。
 * 所以规则不写死一种格式，再用「小红书」三个字做第二判定。
 * 开发第一周按 eval/samples/xhs_clip_samples.csv 的 20 条真机样本回归（M0）。
 */
object XhsLink {

    private val SHORT_LINK = Regex("""(?:https?://)?xhslink\.(?:com|cn)/[a-z]/[A-Za-z0-9]+""")
    private const val BRAND = "小红书"

    /**
     * 从粘贴/剪贴板文字里提取小红书短链。
     * 不是小红书分享文字（无短链，或没有「小红书」字样）返回 null，调用方直接丢弃、不上传、不存。
     */
    fun extract(text: String): String? {
        if (!text.contains(BRAND)) return null
        return SHORT_LINK.find(text)?.value
    }
}