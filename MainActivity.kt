package com.example.parkingtracker

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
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
import com.example.parkingtracker.databinding.ActivityMainBinding
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.material.button.MaterialButton
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private var lat = 0.0
    private var lng = 0.0
    private var spots: MutableList<SpotItem> = mutableListOf()
    private val spotEditors = mutableListOf<Pair<SpotItem, EditText>>()
    private var draftKind = "moto"
    private var draftColor = "#1076D1"
    private val palette = listOf("#1076D1", "#DC2626", "#059669", "#D97706", "#7C3AED", "#0F172A")

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        fetchLocation()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppCompatDelegate.setDefaultNightMode(StorageManager.getTheme(this))
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnTheme.setOnClickListener {
            val next = if (StorageManager.getTheme(this) == AppCompatDelegate.MODE_NIGHT_YES) AppCompatDelegate.MODE_NIGHT_NO else AppCompatDelegate.MODE_NIGHT_YES
            StorageManager.setTheme(this, next)
        }

        binding.bottomNav.setOnItemSelectedListener { item ->
            val isRecord = item.itemId == R.id.nav_record
            binding.tabRecord.visibility = if (isRecord) View.VISIBLE else View.GONE
            binding.tabManage.visibility = if (isRecord) View.GONE else View.VISIBLE
            if (!isRecord) { renderVehicleList(); renderSpotEditors() }
            true
        }

        binding.btnKindMoto.setOnClickListener { draftKind = "moto"; renderPreview() }
        binding.btnKindCar.setOnClickListener { draftKind = "car"; renderPreview() }
        renderPalette()
        renderPreview()

        binding.btnAddVehicle.setOnClickListener {
            val name = binding.etVehicleName.text.toString().trim().take(8)
            if (name.isEmpty()) { Toast.makeText(this, "請輸入車輛名稱", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
            val list = StorageManager.getVehicles(this)
            val id = "v_${System.currentTimeMillis()}"
            list.add(VehicleItem(id, name, draftKind, draftColor))
            StorageManager.saveVehicles(this, list)
            StorageManager.setSelectedVehicle(this, id)
            binding.etVehicleName.setText("")
            ParkingWidgetProvider.updateAll(this)
            refreshUI()
            renderVehicleList()
        }

        binding.spinnerSpots.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                binding.etCustomSpot.visibility = if (pos == spots.size) View.VISIBLE else View.GONE
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        binding.btnSave.setOnClickListener {
            val pos = binding.spinnerSpots.selectedItemPosition
            val spotName = if (pos == spots.size) {
                binding.etCustomSpot.text.toString().trim().ifEmpty { Toast.makeText(this, "請輸入臨時位置", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
            } else {
                val s = spots[pos]
                StorageManager.incrementSpot(this, s.id)
                s.name
            }
            val v = StorageManager.getSelectedVehicle(this)
            StorageManager.updateParking(this, v.id, spotName, binding.etNote.text.toString().trim(), lat, lng)
            ParkingWidgetProvider.updateAll(this)
            refreshUI()
            Toast.makeText(this, "已儲存位置", Toast.LENGTH_SHORT).show()
        }

        binding.btnNav.setOnClickListener {
            val v = StorageManager.getSelectedVehicle(this)
            val uri = if (v.lat != 0.0 && v.lng != 0.0) Uri.parse("google.navigation:q=${v.lat},${v.lng}&mode=w") else Uri.parse("geo:0,0?q=${Uri.encode(v.spot)}")
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        }

        binding.btnShare.setOnClickListener {
            val v = StorageManager.getSelectedVehicle(this)
            val link = if (v.lat != 0.0 && v.lng != 0.0) "https://maps.google.com/?q=${v.lat},${v.lng}" else "https://maps.google.com/?q=${Uri.encode(v.spot)}"
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "【${v.name}】停車位置：${v.spot}
$link")
            }
            startActivity(Intent.createChooser(shareIntent, "分享位置"))
        }

        binding.btnSaveSpots.setOnClickListener {
            val updated = spotEditors.map { (s, et) -> s.copy(name = et.text.toString().trim().ifEmpty { s.name }) }
            StorageManager.saveSpots(this, updated)
            refreshUI()
            renderSpotEditors()
            Toast.makeText(this, "已儲存位置", Toast.LENGTH_SHORT).show()
        }

        binding.btnReset.setOnClickListener {
            StorageManager.resetSpots(this)
            refreshUI()
            renderSpotEditors()
        }

        refreshUI()
        checkLocationPermission()
    }

    private fun refreshUI() {
        renderVehicleChips()
        val v = StorageManager.getSelectedVehicle(this)
        binding.tvVehicleStatus.text = "${v.name}・${v.updatedAt}"
        binding.tvLastSpot.text = v.spot
        binding.tvLastNote.text = if (v.note.isNotBlank()) "註記：${v.note}" else "註記：（無）"
        binding.tvLastCoords.text = if (v.lat != 0.0 && v.lng != 0.0) String.format(Locale.US, "GPS：%.5f, %.5f", v.lat, v.lng) else "GPS：尚未取得"

        spots = StorageManager.getSpots(this)
        val labels = spots.mapIndexed { i, s -> "${i + 1}. ${s.name} (${s.count})" }.toMutableList()
        labels.add("➕ 選單沒有（自行輸入）")
        binding.spinnerSpots.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
    }

    private fun renderVehicleChips() {
        binding.layoutVehicleChips.removeAllViews()
        val list = StorageManager.getVehicles(this)
        val sel = StorageManager.getSelectedVehicle(this)
        list.forEach { v ->
            val btn = MaterialButton(this).apply {
                text = v.name
                setBackgroundColor(Color.parseColor(v.colorHex))
                setTextColor(StorageManager.contrastTextColor(v.colorHex))
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = 12 }
                layoutParams = lp
                setOnClickListener { StorageManager.setSelectedVehicle(this@MainActivity, v.id); ParkingWidgetProvider.updateAll(this@MainActivity); refreshUI() }
            }
            if (v.id == sel.id) btn.alpha = 1f else btn.alpha = 0.72f
            binding.layoutVehicleChips.addView(btn)
        }
    }

    private fun renderPalette() {
        binding.layoutPalette.removeAllViews()
        palette.forEach { hex ->
            val b = MaterialButton(this).apply {
                text = ""
                setBackgroundColor(Color.parseColor(hex))
                layoutParams = LinearLayout.LayoutParams(72, 72).apply { marginEnd = 10 }
                setOnClickListener { draftColor = hex; renderPreview() }
            }
            binding.layoutPalette.addView(b)
        }
    }

    private fun renderPreview() {
        val label = if (draftKind == "car") "汽車圖示" else "機車圖示"
        binding.tvPreview.text = label
        binding.tvPreview.setBackgroundColor(Color.parseColor(draftColor))
        binding.tvPreview.setTextColor(StorageManager.contrastTextColor(draftColor))
    }

    private fun renderVehicleList() {
        binding.layoutVehicles.removeAllViews()
        val list = StorageManager.getVehicles(this)
        list.forEach { v ->
            val tv = TextView(this).apply { text = "${v.name}（${v.spot}）"; setPadding(0, 8, 0, 8) }
            binding.layoutVehicles.addView(tv)
        }
    }

    private fun renderSpotEditors() {
        binding.layoutSpots.removeAllViews()
        spotEditors.clear()
        StorageManager.getSpots(this).forEachIndexed { idx, s ->
            val et = EditText(this).apply { setText(s.name); layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT) }
            binding.layoutSpots.addView(et)
            spotEditors.add(s to et)
        }
    }

    private fun checkLocationPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            fetchLocation()
        } else {
            permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    @SuppressLint("MissingPermission")
    private fun fetchLocation() {
        LocationServices.getFusedLocationProviderClient(this).getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { loc ->
                if (loc != null) {
                    lat = loc.latitude; lng = loc.longitude
                    binding.tvGps.text = String.format(Locale.US, "GPS：%.5f, %.5f", lat, lng)
                }
            }
    }
}
