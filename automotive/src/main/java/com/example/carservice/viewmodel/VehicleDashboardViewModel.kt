package com.example.carservice.viewmodel

import android.car.hardware.CarPropertyValue
import androidx.lifecycle.ViewModel
import com.example.carservice.data.VehicleDashboardState
import com.example.carservice.service.VehicleDashboardService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * ViewModel 层职责：
 * 1. 持有 UI 可观察状态（StateFlow）
 * 2. 接收 Activity/Repository 的事件并转成页面状态
 * 3. 不直接操作 Android View，保证可测试性
 */
class VehicleDashboardViewModel(
    private val dashboardService: VehicleDashboardService = VehicleDashboardService()
) : ViewModel() {
    /** 内部可变状态，仅 ViewModel 内可写 */
    private val _state = MutableStateFlow(VehicleDashboardState())
    /** 对外只读状态，防止外部误改 */
    val state: StateFlow<VehicleDashboardState> = _state.asStateFlow()

    /** 运行时权限清单由业务层统一给出，避免 Activity 硬编码 */
    fun requiredPermissions(): Array<String> = dashboardService.requiredPermissions()

    /** 监听的车辆属性 ID 列表由业务层统一维护 */
    fun monitoredPropertyIds(): IntArray = dashboardService.monitoredPropertyIds()

    /** 车机服务连接后写入车型信息 */
    fun updateCarModel(model: String) {
        _state.value = _state.value.copy(
            connectionStatus = "车载服务已连接",
            carModel = model
        )
    }

    /** Repository 上抛属性事件后，在此完成状态归并 */
    fun onPropertyChanged(value: CarPropertyValue<*>) {
        _state.value = dashboardService.reduceState(_state.value, value)
    }

    /** 权限不完整时更新连接状态文案，提示当前为降级模式 */
    fun onPermissionDenied() {
        _state.value = _state.value.copy(connectionStatus = "权限不完整，部分数据不可用")
    }
}
