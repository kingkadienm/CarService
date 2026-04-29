package com.example.carservice.repository

import android.car.VehiclePropertyIds
import android.car.hardware.CarPropertyValue
import android.car.hardware.property.CarPropertyManager
import android.util.Log
import java.lang.reflect.Modifier
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Repository 层：
 * 1. 封装 CarPropertyManager 的读写与订阅细节
 * 2. 对上层输出统一事件流，隔离底层 API 差异
 * 3. 承担“拿配置/拿 areaId/容错”这类数据访问逻辑
 */
class CarPropertyRepository(
    private val carPropertyManager: CarPropertyManager
) {
    private val tag = "CarPropertyRepository"
    private val registeredPropertyIds = linkedSetOf<Int>()
    /** 使用 SharedFlow 向上游分发属性变化事件 */
    private val _propertyEvents = MutableSharedFlow<CarPropertyValue<*>>(extraBufferCapacity = 128)
    /** 只读事件流，Activity/ViewModel 只订阅不修改 */
    val propertyEvents: SharedFlow<CarPropertyValue<*>> = _propertyEvents.asSharedFlow()

    /** 底层 Car 回调，收到变化后转发到 Flow */
    private val callback = object : CarPropertyManager.CarPropertyEventCallback {
        override fun onChangeEvent(value: CarPropertyValue<*>) {
            logPropertyEvent(value)
            _propertyEvents.tryEmit(value)
        }

        override fun onErrorEvent(propId: Int, areaId: Int) {
            Log.e(
                tag,
                "监听异常: 属性=${resolvePropertyName(propId)}(${describePropertyInChinese(propId)}) id=$propId areaId=$areaId"
            )
        }
    }

    /** 注册车辆当前支持的全部属性监听 */
    fun registerAllSupportedProperties() {
        val propertyIds = carPropertyManager.propertyList.map { it.propertyId }.distinct()
        propertyIds.forEach { propertyId ->
            runCatching {
                val registered = carPropertyManager.registerCallback(
                    callback,
                    propertyId,
                    CarPropertyManager.SENSOR_RATE_UI
                )
                if (registered) {
                    registeredPropertyIds.add(propertyId)
                }
                Log.i(
                    tag,
                    "注册监听: 属性=${resolvePropertyName(propertyId)}(${describePropertyInChinese(propertyId)}) id=$propertyId result=$registered"
                )
            }.onFailure {
                Log.w(
                    tag,
                    "注册失败: 属性=${resolvePropertyName(propertyId)}(${describePropertyInChinese(propertyId)}) id=$propertyId error=${it.message}"
                )
            }
        }
        Log.i(tag, "已尝试注册全部属性监听，总数=${propertyIds.size}，成功数=${registeredPropertyIds.size}")
    }

    /** 页面销毁时解除监听，防止泄漏与重复回调 */
    fun unregisterProperties() {
        runCatching {
            carPropertyManager.unregisterCallback(callback)
            registeredPropertyIds.clear()
            Log.i(tag, "已取消全部属性监听")
        }
    }

    /** 主动读取所有已注册属性当前值，用于首屏与手动刷新 */
    fun fetchAllInitialValues() {
        registeredPropertyIds.forEach { propertyId ->
            getPropertyAreaId(propertyId)?.let { areaId ->
                runCatching {
                    val value = carPropertyManager.getProperty<Any>(propertyId, areaId)
                    logPropertySnapshot(value)
                    _propertyEvents.tryEmit(value)
                }.onFailure {
                    Log.w(
                        tag,
                        "读取初值失败: 属性=${resolvePropertyName(propertyId)}(${describePropertyInChinese(propertyId)}) id=$propertyId areaId=$areaId error=${it.message}"
                    )
                }
            }
        }
    }

    /** 读取车辆品牌+车型，无法读取时返回兜底文案 */
    fun readCarModel(): String {
        val make = runCatching {
            val areaId = getPropertyAreaId(VehiclePropertyIds.INFO_MAKE) ?: 0
            carPropertyManager.getProperty<String>(VehiclePropertyIds.INFO_MAKE, areaId).value
        }.getOrDefault("")
        val model = runCatching {
            val areaId = getPropertyAreaId(VehiclePropertyIds.INFO_MODEL) ?: 0
            carPropertyManager.getProperty<String>(VehiclePropertyIds.INFO_MODEL, areaId).value
        }.getOrDefault("")
        return "$make $model".trim().ifBlank { "Vehicle Connected" }
    }

    /** 控制 AC 开关，返回是否执行成功 */
    fun setHvacAc(enabled: Boolean): Boolean {
        val areaId = getPropertyAreaId(VehiclePropertyIds.HVAC_AC_ON) ?: return false
        return runCatching {
            carPropertyManager.setBooleanProperty(VehiclePropertyIds.HVAC_AC_ON, areaId, enabled)
            true
        }.getOrDefault(false)
    }

    /** 温度增减控制：先读取当前设定值，再写回新值 */
    fun adjustHvacTemperature(delta: Float): Boolean {
        val areaId = getPropertyAreaId(VehiclePropertyIds.HVAC_TEMPERATURE_SET) ?: return false
        return runCatching {
            val current =
                carPropertyManager.getProperty<Float>(VehiclePropertyIds.HVAC_TEMPERATURE_SET, areaId).value
            carPropertyManager.setFloatProperty(
                VehiclePropertyIds.HVAC_TEMPERATURE_SET,
                areaId,
                current + delta
            )
            true
        }.getOrDefault(false)
    }

    /** 不同属性可能有不同区域（主驾/副驾等），这里统一取首个可用 areaId */
    private fun getPropertyAreaId(propertyId: Int): Int? {
        return runCatching {
            carPropertyManager.getCarPropertyConfig(propertyId)?.areaIds?.firstOrNull()
        }.getOrNull()
    }

    private fun logPropertyEvent(value: CarPropertyValue<*>) {
        Log.i(
            tag,
            "属性变化: 属性=${resolvePropertyName(value.propertyId)}(${describePropertyInChinese(value.propertyId)}) " +
                "id=${value.propertyId} areaId=${value.areaId} status=${value.status} value=${formatValue(value.value)} " +
                "time=${value.timestamp}"
        )
    }

    private fun logPropertySnapshot(value: CarPropertyValue<*>) {
        Log.i(
            tag,
            "初值读取: 属性=${resolvePropertyName(value.propertyId)}(${describePropertyInChinese(value.propertyId)}) " +
                "id=${value.propertyId} areaId=${value.areaId} status=${value.status} value=${formatValue(value.value)}"
        )
    }

    private fun formatValue(any: Any?): String {
        return when (any) {
            is FloatArray -> any.joinToString(prefix = "[", postfix = "]")
            is IntArray -> any.joinToString(prefix = "[", postfix = "]")
            is LongArray -> any.joinToString(prefix = "[", postfix = "]")
            is DoubleArray -> any.joinToString(prefix = "[", postfix = "]")
            is BooleanArray -> any.joinToString(prefix = "[", postfix = "]")
            is Array<*> -> any.joinToString(prefix = "[", postfix = "]")
            else -> any?.toString() ?: "null"
        }
    }

    private fun resolvePropertyName(propertyId: Int): String {
        return VEHICLE_PROPERTY_NAME_MAP[propertyId] ?: "UNKNOWN_PROPERTY"
    }

    private fun describePropertyInChinese(propertyId: Int): String {
        return CHINESE_PROPERTY_DESC_MAP[propertyId] ?: "未定义属性"
    }

    companion object {
        private val VEHICLE_PROPERTY_NAME_MAP: Map<Int, String> = runCatching {
            VehiclePropertyIds::class.java.fields
                .filter {
                    Modifier.isStatic(it.modifiers) &&
                        it.type == Int::class.javaPrimitiveType
                }
                .associate { field ->
                    field.getInt(null) to field.name
                }
        }.getOrDefault(emptyMap())

        private val CHINESE_PROPERTY_DESC_MAP: Map<Int, String> = mapOf(
            VehiclePropertyIds.PERF_VEHICLE_SPEED to "车速",
            VehiclePropertyIds.GEAR_SELECTION to "档位",
            VehiclePropertyIds.PARKING_BRAKE_ON to "驻车制动",
            VehiclePropertyIds.HVAC_TEMPERATURE_SET to "空调设定温度",
            VehiclePropertyIds.HVAC_AC_ON to "空调AC开关",
            VehiclePropertyIds.IGNITION_STATE to "点火状态",
            VehiclePropertyIds.PERF_ODOMETER to "总里程",
            VehiclePropertyIds.ENGINE_RPM to "发动机转速",
            VehiclePropertyIds.RANGE_REMAINING to "剩余续航",
            VehiclePropertyIds.FUEL_LEVEL to "燃油量",
            VehiclePropertyIds.EV_BATTERY_LEVEL to "电池电量",
            VehiclePropertyIds.INFO_MAKE to "品牌",
            VehiclePropertyIds.INFO_MODEL to "车型",
            VehiclePropertyIds.NIGHT_MODE to "夜间模式"
        )
    }
}
