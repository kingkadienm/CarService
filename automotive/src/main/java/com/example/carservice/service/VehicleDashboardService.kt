package com.example.carservice.service

import android.car.VehicleGear
import android.car.VehiclePropertyIds
import android.car.hardware.CarPropertyValue
import com.example.carservice.data.VehicleDashboardState
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 业务服务层：
 * 1. 给出权限与属性监听清单
 * 2. 将底层 CarPropertyValue 归一化成 UI 可显示数据
 * 3. 集中维护“属性ID -> 页面字段”的映射规则
 */
class VehicleDashboardService {

    /**
     * 运行时可申请的车机权限。
     * 注意：系统特权权限（如某些 distraction 权限）不放在这里，避免无意义动态申请。
     */
    fun requiredPermissions(): Array<String> = arrayOf(
        "android.car.permission.CAR_SPEED",
        "android.car.permission.CAR_POWERTRAIN",
        "android.car.permission.CAR_ENERGY",
        "android.car.permission.CAR_INFO",
        "android.car.permission.CONTROL_CAR_CLIMATE"
    )

    /**
     * 仪表盘需要订阅的属性 ID。
     * Repository 会按该列表注册回调并抓取初始值。
     */
    fun monitoredPropertyIds(): IntArray = intArrayOf(
        VehiclePropertyIds.PERF_VEHICLE_SPEED,
        VehiclePropertyIds.GEAR_SELECTION,
        VehiclePropertyIds.PARKING_BRAKE_ON,
        VehiclePropertyIds.HVAC_TEMPERATURE_SET,
        VehiclePropertyIds.HVAC_AC_ON,
        VehiclePropertyIds.IGNITION_STATE,
        VehiclePropertyIds.PERF_ODOMETER,
        VehiclePropertyIds.ENGINE_RPM,
        VehiclePropertyIds.RANGE_REMAINING,
        VehiclePropertyIds.FUEL_LEVEL,
        VehiclePropertyIds.EV_BATTERY_LEVEL
    )

    fun reduceState(
        current: VehicleDashboardState,
        value: CarPropertyValue<*>
    ): VehicleDashboardState {
        // 核心归并函数：每个属性只更新自己的字段，其他字段保持不变（copy）
        return when (value.propertyId) {
            VehiclePropertyIds.PERF_VEHICLE_SPEED -> {
                // 系统速度单位通常是 m/s，展示时转成 km/h
                val speedMs = (value.value as? Number)?.toFloat() ?: 0f
                current.copy(speedKmh = (speedMs * 3.6f).roundToInt().toString())
            }

            VehiclePropertyIds.GEAR_SELECTION -> {
                val gear = (value.value as? Number)?.toInt() ?: 0
                current.copy(gear = mapGear(gear))
            }

            VehiclePropertyIds.PARKING_BRAKE_ON -> {
                val on = value.value as? Boolean ?: false
                current.copy(
                    parkingBrake = if (on) "P ON" else "P OFF",
                    parkingBrakeOn = on
                )
            }

            VehiclePropertyIds.HVAC_TEMPERATURE_SET -> {
                // 保留 1 位小数，符合空调温度常见展示
                val temp = (value.value as? Number)?.toFloat() ?: 0f
                current.copy(hvacTemp = String.format(Locale.getDefault(), "%.1f°C", temp))
            }

            VehiclePropertyIds.HVAC_AC_ON -> {
                val on = value.value as? Boolean ?: false
                current.copy(hvacOn = on)
            }

            VehiclePropertyIds.IGNITION_STATE -> {
                val state = (value.value as? Number)?.toInt() ?: 0
                current.copy(ignitionState = mapIgnitionState(state))
            }

            VehiclePropertyIds.PERF_ODOMETER -> {
                val km = ((value.value as? Number)?.toFloat() ?: 0f).roundToInt()
                current.copy(odometer = "$km km")
            }

            VehiclePropertyIds.ENGINE_RPM -> {
                val rpm = ((value.value as? Number)?.toFloat() ?: 0f).roundToInt()
                current.copy(rpm = "$rpm rpm")
            }

            VehiclePropertyIds.RANGE_REMAINING -> {
                val range = ((value.value as? Number)?.toFloat() ?: 0f).roundToInt()
                current.copy(range = "$range km")
            }

            VehiclePropertyIds.FUEL_LEVEL,
            VehiclePropertyIds.EV_BATTERY_LEVEL -> {
                // 油车与电车统一映射到 energy 字段，页面无需关心动力类型
                val energy = (value.value as? Number)?.toFloat() ?: 0f
                current.copy(energy = "${energy.roundToInt()}%")
            }

            else -> current
        }
    }

    /** 将系统档位值映射成用户可读文本 */
    private fun mapGear(gear: Int): String {
        return when (gear) {
            VehicleGear.GEAR_PARK -> "P"
            VehicleGear.GEAR_REVERSE -> "R"
            VehicleGear.GEAR_NEUTRAL -> "N"
            VehicleGear.GEAR_DRIVE -> "D"
            1, 2, 3, 4, 5, 6, 7, 8, 9 -> "D$gear"
            else -> "Unknown($gear)"
        }
    }

    /** 将点火状态值映射成用户可读文本 */
    private fun mapIgnitionState(state: Int): String {
        return when (state) {
            2 -> "OFF"
            3 -> "ACC"
            4 -> "ON"
            5 -> "START"
            else -> "UNKNOWN($state)"
        }
    }
}
