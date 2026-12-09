package com.jtech.gpscamera

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.*
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var root: LinearLayout
    private lateinit var previewView: PreviewView
    private lateinit var captureButton: Button
    private lateinit var locationLabel: TextView
    private lateinit var cameraExecutor: ExecutorService
    private var imageCapture: ImageCapture? = null
    private var currentLocation: Location? = null
    private var frontCamera = false
    private var showingGallery = false
    private lateinit var locationManager: LocationManager

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val cameraOk = grants[Manifest.permission.CAMERA] == true
        if (cameraOk) startCamera()
        if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true || grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true) startLocation()
        refreshLocationLabel()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cameraExecutor = Executors.newSingleThreadExecutor()
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        buildCameraScreen()
        requestNeededPermissions()
    }

    private fun requestNeededPermissions() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) needed += Manifest.permission.CAMERA
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) needed += Manifest.permission.ACCESS_FINE_LOCATION
        if (needed.isNotEmpty()) permissionLauncher.launch(needed.toTypedArray()) else { startCamera(); startLocation() }
    }

    private fun buildCameraScreen() {
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.rgb(5, 17, 38)) }
        val header = TextView(this).apply {
            text = "📍  JTech GPS Camera"; textSize = 21f; setTextColor(Color.WHITE); gravity = Gravity.CENTER_VERTICAL
            setPadding(20, 16, 20, 16); setBackgroundColor(Color.rgb(4, 34, 76)); typeface = Typeface.DEFAULT_BOLD
        }
        root.addView(header, LinearLayout.LayoutParams(-1, 60))
        previewView = PreviewView(this).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
        val previewFrame = FrameLayout(this)
        previewFrame.addView(previewView, FrameLayout.LayoutParams(-1, -1))
        val overlay = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(14, 10, 14, 10); setBackgroundColor(0xB9001028.toInt()) }
        locationLabel = TextView(this).apply { setTextColor(Color.WHITE); textSize = 13f; typeface = Typeface.DEFAULT_BOLD; text = "Waiting for GPS location…" }
        overlay.addView(locationLabel)
        val overlayParams = FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(12, 12, 12, 14) }
        previewFrame.addView(overlay, overlayParams)
        root.addView(previewFrame, LinearLayout.LayoutParams(-1, 0, 1f))

        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(10, 14, 10, 18) }
        val gallery = controlButton("Gallery") { showGallery() }
        val switch = controlButton("Flip") { frontCamera = !frontCamera; startCamera() }
        captureButton = controlButton("●  Capture") { takePhoto() }.apply { textSize = 18f; setBackgroundColor(Color.rgb(0, 115, 230)) }
        controls.addView(gallery, LinearLayout.LayoutParams(0, 54, 1f).apply { setMargins(4, 0, 4, 0) })
        controls.addView(captureButton, LinearLayout.LayoutParams(0, 60, 1.5f).apply { setMargins(4, 0, 4, 0) })
        controls.addView(switch, LinearLayout.LayoutParams(0, 54, 1f).apply { setMargins(4, 0, 4, 0) })
        root.addView(controls)
        setContentView(root)
    }

    private fun controlButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; textSize = 14f; setTextColor(Color.WHITE); setBackgroundColor(Color.rgb(17, 65, 119)); setOnClickListener { action() }
    }

    private fun startCamera() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
            imageCapture = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).setTargetRotation(previewView.display?.rotation ?: 0).build()
            val selector = if (frontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            try { provider.unbindAll(); provider.bindToLifecycle(this, selector, preview, imageCapture) }
            catch (e: Exception) { toast("Unable to start camera: ${e.localizedMessage}") }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun startLocation() {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return
        try {
            val provider = if (fine && locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) LocationManager.GPS_PROVIDER else LocationManager.NETWORK_PROVIDER
            @Suppress("MissingPermission")
            locationManager.getLastKnownLocation(provider)?.let { currentLocation = it; refreshLocationLabel() }
            @Suppress("MissingPermission")
            locationManager.requestLocationUpdates(provider, 2000L, 2f, object : LocationListener {
                override fun onLocationChanged(location: Location) { currentLocation = location; refreshLocationLabel() }
            }, mainLooper)
        } catch (_: Exception) { refreshLocationLabel() }
    }

    private fun refreshLocationLabel() {
        val l = currentLocation
        locationLabel.text = if (l == null) "GPS: Waiting for a location fix…\nEnable Location / GPS for best accuracy" else
            "${l.latitude}, ${l.longitude}\n${SimpleDateFormat("MMM dd, yyyy  hh:mm:ss a", Locale.getDefault()).format(Date())}   •   Accuracy ±${l.accuracy.toInt()} m"
    }

    private fun takePhoto() {
        val capture = imageCapture ?: run { toast("Camera is not ready yet"); return }
        val temp = File(cacheDir, "capture_${System.currentTimeMillis()}.jpg")
        captureButton.isEnabled = false
        capture.takePicture(ImageCapture.OutputFileOptions.Builder(temp).build(), cameraExecutor, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                try {
                    val saved = createStampedImage(temp)
                    runOnUiThread { captureButton.isEnabled = true; toast("Photo saved to Pictures/JTechGPS") }
                } catch (e: Exception) { runOnUiThread { captureButton.isEnabled = true; toast("Could not save photo: ${e.localizedMessage}") } }
                finally { temp.delete() }
            }
            override fun onError(exception: ImageCaptureException) { runOnUiThread { captureButton.isEnabled = true; toast("Capture failed: ${exception.localizedMessage}") } }
        })
    }

    private fun createStampedImage(source: File): Uri {
        var bitmap = BitmapFactory.decodeFile(source.absolutePath) ?: throw IllegalStateException("Could not read captured photo")
        val originalExif = ExifInterface(source.absolutePath)
        val orientation = originalExif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
        }
        if (!matrix.isIdentity) bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        val stamped = bitmap.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(stamped)
        val pad = stamped.width * 0.035f
        val boxHeight = stamped.height * 0.19f
        val left = pad; val top = stamped.height - boxHeight - pad; val right = stamped.width - pad; val bottom = stamped.height - pad
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = 0xCC061A35.toInt(); canvas.drawRoundRect(left, top, right, bottom, 24f, 24f, paint)
        paint.color = Color.WHITE; paint.typeface = Typeface.create("sans-serif", Typeface.BOLD); paint.textSize = stamped.width * 0.034f
        val loc = currentLocation
        val lines = if (loc == null) listOf("JTech GPS Camera", "GPS location unavailable", SimpleDateFormat("MMM dd, yyyy  hh:mm:ss a", Locale.getDefault()).format(Date())) else listOf(
            "JTech GPS Camera", "${loc.latitude}°, ${loc.longitude}°", SimpleDateFormat("MMM dd, yyyy  hh:mm:ss a", Locale.getDefault()).format(Date()), "Accuracy ±${loc.accuracy.toInt()} m"
        )
        var y = top + stamped.width * 0.052f
        for ((index, line) in lines.withIndex()) { canvas.drawText(line, left + pad * 0.55f, y, paint); y += stamped.width * if (index == 0) 0.043f else 0.041f }

        val name = "JTechGPS_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/JTechGPS")
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: throw IllegalStateException("Media storage unavailable")
        contentResolver.openOutputStream(uri)?.use { stream -> stamped.compress(Bitmap.CompressFormat.JPEG, 94, stream) } ?: throw IllegalStateException("Could not write image")
        val exif = contentResolver.openFileDescriptor(uri, "rw")?.use { fd -> ExifInterface(fd.fileDescriptor) }
        if (loc != null && exif != null) { exif.setLatLong(loc.latitude, loc.longitude); exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date())); exif.saveAttributes() }
        bitmap.recycle(); if (stamped !== bitmap) stamped.recycle()
        return uri
    }

    private fun showGallery() {
        showingGallery = true
        root.removeAllViews()
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(12, 8, 12, 8); setBackgroundColor(Color.rgb(4, 34, 76)) }
        header.addView(controlButton("‹ Back") { buildCameraScreen(); startCamera() })
        header.addView(TextView(this).apply { text = "  GPS Photo Gallery"; textSize = 20f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE) })
        root.addView(header, LinearLayout.LayoutParams(-1, 60))
        val scroll = ScrollView(this); val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(8, 8, 8, 8) }
        scroll.addView(list); root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val uris = queryPhotos()
        if (uris.isEmpty()) list.addView(TextView(this).apply { text = "No GPS photos yet. Capture your first photo."; setTextColor(Color.WHITE); textSize = 16f; setPadding(18, 28, 18, 18) })
        uris.forEach { uri ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(8, 8, 8, 8); setBackgroundColor(Color.rgb(12, 37, 68)) }
            val image = ImageView(this).apply { setImageURI(uri); scaleType = ImageView.ScaleType.CENTER_CROP }
            row.addView(image, LinearLayout.LayoutParams(116, 116))
            val detail = TextView(this).apply { setTextColor(Color.WHITE); textSize = 13f; text = photoDescription(uri); setPadding(12, 8, 8, 8) }
            row.addView(detail, LinearLayout.LayoutParams(0, -2, 1f))
            row.setOnClickListener { openMap(uri, true) }
            list.addView(row, LinearLayout.LayoutParams(-1, 132).apply { setMargins(0, 0, 0, 8) })
        }
        setContentView(root)
    }

    private fun queryPhotos(): List<Uri> {
        val result = mutableListOf<Uri>()
        val projection = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED)
        val selection = if (Build.VERSION.SDK_INT >= 29) "${MediaStore.Images.Media.RELATIVE_PATH}=?" else null
        val args = if (selection != null) arrayOf("Pictures/JTechGPS/") else null
        contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, projection, selection, args, "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            while (c.moveToNext()) result += Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(idCol).toString())
        }
        return result
    }

    private fun photoDescription(uri: Uri): String {
        return try {
            contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                val exif = ExifInterface(pfd.fileDescriptor); val ll = FloatArray(2)
                if (exif.getLatLong(ll)) "${ll[0]}, ${ll[1]}\nTap to open location in Google Maps" else "GPS data unavailable\nTap to view photo"
            } ?: "Tap to open photo"
        } catch (_: Exception) { "Tap to open photo" }
    }

    private fun openMap(uri: Uri, fromGallery: Boolean) {
        try {
            val coords = FloatArray(2)
            val hasGps = contentResolver.openFileDescriptor(uri, "r")?.use { ExifInterface(it.fileDescriptor).getLatLong(coords) } ?: false
            if (hasGps) {
                val mapUri = Uri.parse("https://www.google.com/maps/search/?api=1&query=${coords[0]},${coords[1]}")
                startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, mapUri))
            } else if (!fromGallery) toast("Photo saved, but GPS fix was not available. The photo has no map pin.")
            else toast("This photo does not contain GPS coordinates.")
        } catch (e: Exception) { toast("Unable to read photo GPS information") }
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    override fun onDestroy() { super.onDestroy(); cameraExecutor.shutdown(); try { locationManager.removeUpdates(locationListener) } catch (_: Exception) {} }
    private val locationListener = object : LocationListener { override fun onLocationChanged(location: Location) { currentLocation = location; refreshLocationLabel() } }
}
