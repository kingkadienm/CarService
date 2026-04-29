package com.example.carservice.data

/**
 * 仪表盘页面的单一状态源（Single Source of Truth）。
 * UI 不直接依赖 Car API，而是只消费这个状态对象，便于：
 * 1. 解耦 UI 与底层车机数据源
 * 2. 统一默认值与空值展示策略
 * 3. 后续迁移 Compose/多页面复用
 */
data class VehicleDashboardState(
    /** 连接状态文案，例如“等待连接”“已连接”“权限不完整” */
    val connectionStatus: String = "等待连接车载服务",
    /** 车辆品牌+车型，例如“Toyota Camry” */
    val carModel: String = "--",
    /** 速度（km/h），此处使用字符串便于直接绑定 TextView */
    val speedKmh: String = "0",
    /** 档位文案：P/R/N/D/... */
    val gear: String = "--",
    /** 驻车状态文案 */
    val parkingBrake: String = "--",
    /** 驻车布尔值，用于控制颜色和可视状态 */
    val parkingBrakeOn: Boolean = false,
    /** 空调设定温度文案，例如“23.5°C” */
    val hvacTemp: String = "--.-°C",
    /** AC 开关状态 */
    val hvacOn: Boolean = false,
    /** 油量或电量统一显示百分比 */
    val energy: String = "--%",
    /** 总里程文案 */
    val odometer: String = "-- km",
    /** 发动机转速文案 */
    val rpm: String = "-- rpm",
    /** 剩余续航文案 */
    val range: String = "-- km",
    /** 点火状态文案：OFF/ACC/ON/START */
    val ignitionState: String = "--"
)
