package com.example.carservice

import android.car.Car
import android.car.drivingstate.CarUxRestrictionsManager
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.carservice.data.VehicleDashboardState
import com.example.carservice.databinding.ActivityMainBinding
import com.example.carservice.repository.CarPropertyRepository
import com.example.carservice.viewmodel.VehicleDashboardViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * 主页面（Controller 层）职责：
 * 1. 处理 Android 生命周期与权限交互
 * 2. 绑定按钮点击等 UI 事件
 * 3. 订阅 ViewModel 状态并渲染界面
 * 4. 接入 UXR（驾驶分心限制）做可交互降级
 *
 * 不在此处直接做“属性ID -> 业务字段”的转换，转换逻辑放到 Service。
 */
class MainActivity : BaseCarActivity<ActivityMainBinding>(ActivityMainBinding::inflate) {

    private val viewModel: VehicleDashboardViewModel by viewModels()
    /** 仅负责数据访问，Activity 只调用其能力，不关心底层细节 */
    private var repository: CarPropertyRepository? = null
    /** UXR 管理器：用于监听驾驶安全限制 */
    private var uxRestrictionsManager: CarUxRestrictionsManager? = null
    /** UXR 变化监听器：限制变化后立即调整控件可用性 */
    private val uxRestrictionsListener =
        CarUxRestrictionsManager.OnUxRestrictionsChangedListener { restrictions ->
            val restricted = restrictions?.isRequiresDistractionOptimization ?: false
            applyUxRestriction(restricted)
        }

    /**
     * 动态权限回调：
     * - 全给：正常初始化
     * - 部分缺失：提示降级，但仍尝试初始化可访问属性
     */
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.entries.all { it.value }
        if (!allGranted) {
            viewModel.onPermissionDenied()
            Toast.makeText(this, "缺少部分权限，已降级显示", Toast.LENGTH_SHORT).show()
        }
        initVehicleData()
    }

    /** 页面初始化：先建立状态订阅，再绑定按钮事件 */
    override fun initView() {
        collectUiState()
        bindActions()
    }

    /** Car 服务就绪后，先创建 Repository，再进入 UXR/权限流程 */
    override fun onCarServiceReady() {
        val manager = carPropertyManager ?: return
        repository = CarPropertyRepository(manager)
        initUxRestrictions()
        checkAndRequestPermissions()
    }

    /** 订阅 UI 状态流，状态变化即渲染 */
    private fun collectUiState() {
        lifecycleScope.launchWhenStarted {
            viewModel.state.collectLatest { render(it) }
        }
    }

    /** 绑定页面控制按钮 */
    private fun bindActions() {
        // AC 开关：根据当前状态取反后写回
        binding.btnAcToggle.setOnClickListener {
            val state = viewModel.state.value
            val ok = repository?.setHvacAc(!state.hvacOn) ?: false
            if (!ok) {
                Toast.makeText(this, "空调控制失败", Toast.LENGTH_SHORT).show()
            }
        }
        // 温度升高
        binding.btnTempUp.setOnClickListener {
            val ok = repository?.adjustHvacTemperature(0.5f) ?: false
            if (!ok) {
                Toast.makeText(this, "温度调节失败", Toast.LENGTH_SHORT).show()
            }
        }
        // 温度降低
        binding.btnTempDown.setOnClickListener {
            val ok = repository?.adjustHvacTemperature(-0.5f) ?: false
            if (!ok) {
                Toast.makeText(this, "温度调节失败", Toast.LENGTH_SHORT).show()
            }
        }
        // 手动刷新：主动拉取一次所有监控属性当前值
        binding.btnRefresh.setOnClickListener {
            repository?.fetchAllInitialValues()
        }
    }

    /** 权限检查：只申请缺失项，避免重复弹窗 */
    private fun checkAndRequestPermissions() {
        val missingPermissions = viewModel.requiredPermissions().filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missingPermissions.isEmpty()) {
            initVehicleData()
        } else {
            requestPermissionLauncher.launch(missingPermissions.toTypedArray())
        }
    }

    /**
     * 数据初始化顺序：
     * 1. 读取静态信息（车型）
     * 2. 注册属性监听
     * 3. 读取初始值
     * 4. 订阅属性事件流并推给 ViewModel
     */
    private fun initVehicleData() {
        val repo = repository ?: return
        viewModel.updateCarModel(repo.readCarModel())
        repo.registerAllSupportedProperties()
        repo.fetchAllInitialValues()
        lifecycleScope.launch {
            repo.propertyEvents.collectLatest {
                viewModel.onPropertyChanged(it)
            }
        }
    }

    /** 接入 UXR：监听当前驾驶限制，限制变化后实时生效 */
    private fun initUxRestrictions() {
        val carInstance = car ?: return
        runCatching {
            val manager =
                carInstance.getCarManager(Car.CAR_UX_RESTRICTION_SERVICE) as CarUxRestrictionsManager
            uxRestrictionsManager = manager
            manager.registerListener(uxRestrictionsListener)
            val restricted = manager.currentCarUxRestrictions?.isRequiresDistractionOptimization ?: false
            applyUxRestriction(restricted)
        }
    }

    /**
     * 按 UXR 状态禁用高分心交互。
     * 读取类按钮（刷新）保留可用，控制类按钮禁用。
     */
    private fun applyUxRestriction(restricted: Boolean) {
        binding.btnAcToggle.isEnabled = !restricted
        binding.btnTempUp.isEnabled = !restricted
        binding.btnTempDown.isEnabled = !restricted
        binding.btnRefresh.isEnabled = true
        if (restricted) {
            Toast.makeText(this, "当前驾驶状态受限，控制功能已禁用", Toast.LENGTH_SHORT).show()
        }
    }

    /** 单向渲染：把状态对象完整映射到视图 */
    private fun render(state: VehicleDashboardState) {
        binding.tvCarModel.text = "${state.carModel} | ${state.connectionStatus}"
        binding.tvSpeedValue.text = state.speedKmh
        binding.tvGearValue.text = state.gear
        binding.tvFuelValue.text = state.energy
        binding.tvParkingBrake.text = state.parkingBrake
        binding.tvHvacTemp.text = state.hvacTemp
        binding.tvHvacStatus.text = if (state.hvacOn) "AC ON" else "AC OFF"
        binding.tvHvacStatus.setTextColor(
            if (state.hvacOn) getColor(android.R.color.holo_blue_light)
            else getColor(android.R.color.darker_gray)
        )
        binding.tvParkingBrake.setTextColor(
            if (state.parkingBrakeOn) getColor(android.R.color.holo_red_light)
            else getColor(android.R.color.white)
        )
        binding.tvOdometerValue.text = state.odometer
        binding.tvRpmValue.text = state.rpm
        binding.tvRangeValue.text = state.range
        binding.tvIgnitionValue.text = state.ignitionState
    }

    /** 页面销毁时释放监听，避免内存泄漏与重复回调 */
    override fun onDestroy() {
        uxRestrictionsManager?.unregisterListener()
        repository?.unregisterProperties()
        super.onDestroy()
    }
}
