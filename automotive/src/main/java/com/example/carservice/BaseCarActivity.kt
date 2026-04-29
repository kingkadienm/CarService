package com.example.carservice

import android.car.Car
import android.car.hardware.property.CarPropertyManager
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.viewbinding.ViewBinding

abstract class BaseCarActivity<VB : ViewBinding>(
    private val inflate: (LayoutInflater) -> VB
) : AppCompatActivity() {

    private var _binding: VB? = null
    protected val binding get() = _binding!!

    protected var car: Car? = null
    protected var carPropertyManager: CarPropertyManager? = null

    private val TAG = "BaseCarActivity"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d(TAG, "onCreate")
        enableEdgeToEdge()
        _binding = inflate(layoutInflater)
        setContentView(binding.root)
        initView()
        handleWindowInsets()
        initCarService()
    }

    protected abstract fun initView()

    private fun handleWindowInsets() {
        val root = findViewById<android.view.View>(android.R.id.content)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, 0, 0, systemBars.bottom)
            insets
        }
    }

    private fun initCarService() {
        Log.d(TAG, "initCarService: Starting connection...")
        // 使用带回调的异步创建方式，确保 CarService 真正就绪
        car = Car.createCar(this, null, Car.CAR_WAIT_TIMEOUT_WAIT_FOREVER) { carInstance, ready ->
            Log.d(TAG, "Car Service connection ready: $ready")
            if (ready) {
                try {
                    carPropertyManager =
                        carInstance.getCarManager(Car.PROPERTY_SERVICE) as CarPropertyManager
                    Log.d(TAG, "CarPropertyManager obtained")
                    runOnUiThread {
                        onCarServiceReady()
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to get CarPropertyManager", e)
                }
            } else {
                Log.w(TAG, "Car Service not ready")
            }
        }
    }

    /**
     * 当车载服务真正连接成功后回调，子类在此进行初始化
     */
    abstract fun onCarServiceReady()

    override fun onDestroy() {
        Log.d(TAG, "onDestroy")
        super.onDestroy()
        car?.disconnect()
        _binding = null
    }
}
