package com.shiguangdao.app.home

/**
 * 出发页状态（T2.7.1 骨架，mock 数据）。
 * 数据契约对齐 design.md §2.2（服务端就绪后由真实 API 填充，结构不变）。
 */
data class HomeUiState(
    val spaceName: String = "耿耿 和 余淮",
    val solo: Boolean = false,
    val dashboard: Dashboard = Dashboard(),
    val clipHintLink: String? = null,
) {
    /** 仪表盘两行（F3-R7/R8）：一行统计 + 环形图，一行城市摘要 */
    data class Dashboard(
        val totalSpots: Int = 0,
        val visited: Int = 0,
        val cityCount: Int = 0,
        val topCities: List<String> = emptyList(),
    ) {
        val visitedPercent: Int get() = if (totalSpots == 0) 0 else visited * 100 / totalSpots
        val notVisited: Int get() = totalSpots - visited
    }
}

/** mock 数据（原型演示值；N3 联调后换真实 API） */
val HOME_MOCK = HomeUiState(
    spaceName = "耿耿 和 余淮",
    solo = false,
    dashboard = HomeUiState.Dashboard(
        totalSpots = 28,
        visited = 7,
        cityCount = 7,
        topCities = listOf("青岛 9", "哈尔滨 2", "吉林 3"),
    ),
)