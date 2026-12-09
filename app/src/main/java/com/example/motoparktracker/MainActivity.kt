package com.example.motoparktracker

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import com.example.motoparktracker.databinding.ActivityMainBinding
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var currentLat: Double = 0.0
    private var currentLng: Double = 0.0
    private var currentSpots: MutableList<FrequentSpot> = mutableListOf()
    private val spotEditTexts: MutableList<Pair<FrequentSpot, EditText>> = mutableListOf()

    private val quickNotes = listOf(
        "電線桿旁", "有遮雨棚", "最内側角落", "監視器下方",
        "靠近出口", "紅色機車旁", "柱子旁邊", "人行道車格"
    )

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            fetchCurrentLocation()
        } else {
            binding.tvGpsStatus.text = "⚠️ 未取得定位權限（仍可手動記錄位置）"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppCompatDelegate.setDefaultNightMode(StorageManager.getThemeMode(this))
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupThemeToggle()
        setupBottomNav()
        setupQuickNoteChips()
        setupListeners()

        refreshAllUI()
        checkAndFetchLocation()
    }

    override fun onResume() {
        super.onResume()
        refreshAllUI()
    }

    private fun setupThemeToggle() {
        updateThemeButtonText()
        binding.btnThemeToggle.setOnClickListener {
            val current = StorageManager.getThemeMode(this)
            val next = if (current == AppCompatDelegate.MODE_NIGHT_YES) {
                AppCompatDelegate.MODE_NIGHT_NO
            } else {
                AppCompatDelegate.MODE_NIGHT_YES
            }
            StorageManager.setThemeMode(this, next)
            updateThemeButtonText()
        }
    }

    private fun updateThemeButtonText() {
        val isDark = StorageManager.getThemeMode(this) == AppCompatDelegate.MODE_NIGHT_YES
        binding.btnThemeToggle.text = if (isDark) "☀️ 淺色" else "🌙 深色"
    }

    private fun setupBottomNav() {
        binding.bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_record -> {
                    binding.tabRecord.visibility = View.VISIBLE
                    binding.tabSpots.visibility = View.GONE
                    true
                }
                R.id.nav_spots -> {
                    binding.tabRecord.visibility = View.GONE
                    binding.tabSpots.visibility = View.VISIBLE
                    renderSpotEditors()
                    renderVehicleManager()
                    true
                }
                else -> false
            }
        }
    }

    private fun setupQuickNoteChips() {
        binding.chipGroupQuickNotes.removeAllViews()
        quickNotes.forEach { label ->
            val chip = Chip(this).apply {
                text = "+ $label"
                isCheckable = false
                setOnClickListener {
                    val existing = binding.etNote.text?.toString()?.trim().orEmpty()
                    val updated = if (existing.isEmpty()) label else "$existing、$label"
                    binding.etNote.setText(updated)
                    binding.etNote.setSelection(updated.length)
                }
            }
            binding.chipGroupQuickNotes.addView(chip)
        }
    }

    private fun setupListeners() {
        binding.btnRefreshGps.setOnClickListener {
            checkAndFetchLocation()
        }

        binding.spinnerSpots.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                // 最後一項為「➕ 選單沒有（自行輸入臨時位置）」
                val isCustom = position == currentSpots.size
                binding.layoutCustomSpot.visibility = if (isCustom) View.VISIBLE else View.GONE
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        binding.btnSaveParking.setOnClickListener {
            val pos = binding.spinnerSpots.selectedItemPosition
            val isCustom = pos == currentSpots.size
            val chosenSpotName: String

            if (isCustom) {
                chosenSpotName = binding.etCustomSpot.text?.toString()?.trim().orEmpty()
                if (chosenSpotName.isEmpty()) {
                    Toast.makeText(this, "請輸入臨時停車位置名稱", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
            } else {
                val spot = currentSpots[pos]
                chosenSpotName = spot.name
                StorageManager.incrementSpotCount(this, spot.id)
            }

            val note = binding.etNote.text?.toString()?.trim().orEmpty()
            val vehicle = StorageManager.getSelectedVehicle(this)
            val latToSave = if (currentLat != 0.0) currentLat else vehicle.lat
            val lngToSave = if (currentLng != 0.0) currentLng else vehicle.lng

            StorageManager.updateVehicleParking(
                context = this,
                vehicleId = vehicle.id,
                spotName = chosenSpotName,
                note = note,
                lat = latToSave,
                lng = lngToSave
            )

            ParkingWidgetProvider.updateAllWidgets(this)
            refreshAllUI()
            Toast.makeText(this, "✅ 已儲存「${vehicle.name}」停車位置！", Toast.LENGTH_SHORT).show()
        }

        binding.btnNavigateCar.setOnClickListener {
            val vehicle = StorageManager.getSelectedVehicle(this)
            val mapUri = if (vehicle.lat != 0.0 && vehicle.lng != 0.0) {
                Uri.parse("google.navigation:q=${vehicle.lat},${vehicle.lng}&mode=w")
            } else {
                Uri.parse("geo:0,0?q=${Uri.encode(vehicle.spotName)}")
            }
            val intent = Intent(Intent.ACTION_VIEW, mapUri).apply {
                setPackage("com.google.android.apps.maps")
            }
            if (intent.resolveActivity(packageManager) != null) {
                startActivity(intent)
            } else {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(vehicle.spotName)}")))
            }
        }

        binding.btnAddVehicle.setOnClickListener {
            val name = binding.etNewVehicle.text?.toString()?.trim().orEmpty()
            if (name.isEmpty()) {
                Toast.makeText(this, "請輸入車輛名稱", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val vehicles = StorageManager.getVehicles(this)
            val newId = "v_${System.currentTimeMillis()}"
            vehicles.add(VehicleRecord(id = newId, name = "🏍️ $name"))
            StorageManager.saveVehicles(this, vehicles)
            StorageManager.setSelectedVehicleId(this, newId)
            binding.etNewVehicle.setText("")
            ParkingWidgetProvider.updateAllWidgets(this)
            refreshAllUI()
            renderVehicleManager()
            Toast.makeText(this, "已新增車輛：$name", Toast.LENGTH_SHORT).show()
        }

        binding.btnSaveSpots.setOnClickListener {
            val updatedList = spotEditTexts.map { (spot, et) ->
                val newName = et.text.toString().trim().ifEmpty { spot.name }
                spot.copy(name = newName)
            }
            StorageManager.saveSpots(this, updatedList)
            refreshAllUI()
            renderSpotEditors()
            Toast.makeText(this, "✅ 常用位置已更新！", Toast.LENGTH_SHORT).show()
        }

        binding.btnResetCounts.setOnClickListener {
            StorageManager.resetSpotCounts(this)
            refreshAllUI()
            renderSpotEditors()
            Toast.makeText(this, "已歸零所有選擇次數", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshAllUI() {
        renderVehicleChips()
        renderCurrentVehicleCard()
        renderSpotsSpinner()
    }

    private fun renderVehicleChips() {
        binding.layoutVehicleChips.removeAllViews()
        val vehicles = StorageManager.getVehicles(this)
        val selected = StorageManager.getSelectedVehicle(this)

        vehicles.forEach { v ->
            val btn = MaterialButton(
                this,
                null,
                if (v.id == selected.id) com.google.android.material.R.attr.materialButtonStyle
                else com.google.android.material.R.attr.materialButtonOutlinedStyle
            ).apply {
                text = v.name
                textSize = 13f
                cornerRadius = 24
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = 10 }
                layoutParams = lp
                setOnClickListener {
                    StorageManager.setSelectedVehicleId(this@MainActivity, v.id)
                    ParkingWidgetProvider.updateAllWidgets(this@MainActivity)
                    refreshAllUI()
                }
            }
            binding.layoutVehicleChips.addView(btn)
        }
    }

    private fun renderCurrentVehicleCard() {
        val v = StorageManager.getSelectedVehicle(this)
        binding.tvCurrentVehicleTitle.text = "${v.name}・目前停放狀態"
        binding.tvLastSavedTime.text = "更新：${v.updatedAt}"
        binding.tvLastSpot.text = v.spotName
        binding.tvLastNote.text = if (v.note.isNotBlank()) "註記：${v.note}" else "註記：（無）"
        binding.tvLastCoords.text = if (v.lat != 0.0 && v.lng != 0.0) {
            String.format(Locale.US, "GPS 座標：%.5f, %.5f", v.lat, v.lng)
        } else {
            "GPS 座標：尚未取得"
        }
    }

    private fun renderSpotsSpinner() {
        currentSpots = StorageManager.getSpots(this)
        val displayList = currentSpots.mapIndexed { idx, spot ->
            if (spot.count > 0) "${idx + 1}. ${spot.name}（已停 ${spot.count} 次）"
            else "${idx + 1}. ${spot.name}"
        }.toMutableList()
        displayList.add("➕ 選單沒有（自行輸入臨時位置）")

        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, displayList)
        binding.spinnerSpots.adapter = adapter
    }

    private fun renderSpotEditors() {
        binding.layoutSpotEditors.removeAllViews()
        spotEditTexts.clear()
        val spots = StorageManager.getSpots(this)

        spots.forEachIndexed { index, spot ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, 8, 0, 8)
            }

            val rankTv = TextView(this).apply {
                text = "#${index + 1}"
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.primary))
                setPadding(0, 0, 16, 0)
            }

            val et = EditText(this).apply {
                setText(spot.name)
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
                setBackgroundResource(R.drawable.bg_widget_btn_secondary)
                setPadding(24, 18, 24, 18)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val countTv = TextView(this).apply {
                text = "${spot.count}次"
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
                setPadding(16, 0, 0, 0)
            }

            row.addView(rankTv)
            row.addView(et)
            row.addView(countTv)
            binding.layoutSpotEditors.addView(row)
            spotEditTexts.add(spot to et)
        }
    }

    private fun renderVehicleManager() {
        binding.layoutManageVehicles.removeAllViews()
        val vehicles = StorageManager.getVehicles(this)

        vehicles.forEach { v ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, 6, 0, 6)
            }

            val tv = TextView(this).apply {
                text = "${v.name}（目前：${v.spotName}）"
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            row.addView(tv)

            if (vehicles.size > 1) {
                val delBtn = MaterialButton(
                    this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle
                ).apply {
                    text = "刪除"
                    textSize = 12f
                    setOnClickListener {
                        val updated = StorageManager.getVehicles(this@MainActivity).filter { it.id != v.id }
                        StorageManager.saveVehicles(this@MainActivity, updated)
                        ParkingWidgetProvider.updateAllWidgets(this@MainActivity)
                        refreshAllUI()
                        renderVehicleManager()
                    }
                }
                row.addView(delBtn)
            }

            binding.layoutManageVehicles.addView(row)
        }
    }

    private fun checkAndFetchLocation() {
        val fineGranted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (fineGranted || coarseGranted) {
            fetchCurrentLocation()
        } else {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun fetchCurrentLocation() {
        binding.tvGpsStatus.text = "📡 正在抓取目前 GPS 定位..."
        val fusedClient = LocationServices.getFusedLocationProviderClient(this)
        fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { location ->
                if (location != null) {
                    currentLat = location.latitude
                    currentLng = location.longitude
                    binding.tvGpsStatus.text = String.format(
                        Locale.US,
                        "✅ 已取得 GPS：%.5f, %.5f",
                        currentLat,
                        currentLng
                    )
                } else {
                    binding.tvGpsStatus.text = "⚠️ 室內訊號較弱，將使用上次座標或地點名稱"
                }
            }
            .addOnFailureListener {
                binding.tvGpsStatus.text = "⚠️ GPS 抓取失敗，請確認手機定位已開啟"
            }
    }
}
