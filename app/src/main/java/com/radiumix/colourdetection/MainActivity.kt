package com.radiumix.colourdetection

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.glance.visibility
import androidx.palette.graphics.Palette
import com.radiumix.colourdetection.databinding.ActivityMainBinding // Import ViewBinding class
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding // Declare ViewBinding variable
    private var currentPhotoPath: String? = null // For storing camera image path

    // ActivityResultLauncher for Camera
    private val cameraLauncher: ActivityResultLauncher<Intent> =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                currentPhotoPath?.let { path ->
                    val imageBitmap = BitmapFactory.decodeFile(path)
                    binding.imageView.setImageBitmap(imageBitmap)
                    extractColors(imageBitmap)
                } ?: run {
                    // Fallback for some devices that return data in intent
                    result.data?.extras?.get("data")?.let {
                        val imageBitmap = it as Bitmap
                        binding.imageView.setImageBitmap(imageBitmap)
                        extractColors(imageBitmap)
                    }
                }
            }
        }

    // ActivityResultLauncher for Gallery
    private val galleryLauncher: ActivityResultLauncher<Intent> =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                result.data?.data?.let { uri ->
                    try {
                        val imageStream = contentResolver.openInputStream(uri)
                        val selectedImage = BitmapFactory.decodeStream(imageStream)
                        binding.imageView.setImageBitmap(selectedImage)
                        extractColors(selectedImage)
                    } catch (e: IOException) {
                        e.printStackTrace()
                        Toast.makeText(this, "Failed to load image", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

    // ActivityResultLauncher for Permission
    private val requestPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted: Boolean ->
            if (isGranted) {
                // Permission is granted. Continue the action
                openCamera() // Or openGallery() depending on which button was clicked
            } else {
                Toast.makeText(this, "Permission denied. Cannot access camera/gallery.", Toast.LENGTH_LONG).show()
                // Optionally, explain why the app needs this permission and guide the user to settings.
                showPermissionDeniedDialog()
            }
        }


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater) // Initialize ViewBinding
        setContentView(binding.root) // Set content view using ViewBinding

        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        binding.buttonOpenCamera.setOnClickListener {
            checkCameraPermissionAndOpenCamera()
        }

        binding.buttonOpenGallery.setOnClickListener {
            checkGalleryPermissionAndOpenGallery()
        }
    }

    private fun checkCameraPermissionAndOpenCamera() {
        when {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED -> {
                openCamera()
            }
            shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) -> {
                // Show an explanation to the user *asynchronously*
                showPermissionRationaleDialog(Manifest.permission.CAMERA) {
                    requestPermissionLauncher.launch(Manifest.permission.CAMERA)
                }
            }
            else -> {
                requestPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }
    }

    private fun checkGalleryPermissionAndOpenGallery() {
        // For Android 13+ (API 33+), use READ_MEDIA_IMAGES
        // For older versions, use READ_EXTERNAL_STORAGE
        val permission = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

        when {
            ContextCompat.checkSelfPermission(
                this,
                permission
            ) == PackageManager.PERMISSION_GRANTED -> {
                openGallery()
            }
            shouldShowRequestPermissionRationale(permission) -> {
                showPermissionRationaleDialog(permission) {
                    requestPermissionLauncher.launch(permission)
                }
            }
            else -> {
                requestPermissionLauncher.launch(permission)
            }
        }
    }

    private fun showPermissionRationaleDialog(permission: String, onPositiveClick: () -> Unit) {
        val message = when (permission) {
            Manifest.permission.CAMERA -> "This app needs camera access to take pictures for color detection."
            Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_EXTERNAL_STORAGE ->
                "This app needs gallery access to select images for color detection."
            else -> "This app needs this permission to function correctly."
        }
        AlertDialog.Builder(this)
            .setTitle("Permission Needed")
            .setMessage(message)
            .setPositiveButton("OK") { _, _ -> onPositiveClick() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showPermissionDeniedDialog() {
        AlertDialog.Builder(this)
            .setTitle("Permission Denied")
            .setMessage("You have denied a required permission. To use this feature, please enable the permission in the app settings.")
            .setPositiveButton("Go to Settings") { _, _ ->
                // Intent to open app settings
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                val uri = Uri.fromParts("package", packageName, null)
                intent.data = uri
                startActivity(intent)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }


    @Throws(IOException::class)
    private fun createImageFile(): File {
        // Create an image file name
        val timeStamp: String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val storageDir: File? = getExternalFilesDir(Environment.DIRECTORY_PICTURES)
        return File.createTempFile(
            "JPEG_${timeStamp}_", /* prefix */
            ".jpg", /* suffix */
            storageDir /* directory */
        ).apply {
            // Save a file: path for use with ACTION_VIEW intents
            currentPhotoPath = absolutePath
        }
    }

    private fun openCamera() {
        val takePictureIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        // Ensure that there's a camera activity to handle the intent
        if (takePictureIntent.resolveActivity(packageManager) != null) {
            // Create the File where the photo should go
            var photoFile: File? = null
            try {
                photoFile = createImageFile()
            } catch (ex: IOException) {
                // Error occurred while creating the File
                Log.e("MainActivity", "Error creating image file", ex)
                Toast.makeText(this, "Error creating image file", Toast.LENGTH_SHORT).show()
            }
            // Continue only if the File was successfully created
            photoFile?.also {
                val photoURI: Uri = FileProvider.getUriForFile(
                    this,
                    "${applicationContext.packageName}.provider", // Make sure this matches AndroidManifest
                    it
                )
                takePictureIntent.putExtra(MediaStore.EXTRA_OUTPUT, photoURI)
                try {
                    cameraLauncher.launch(takePictureIntent)
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(this, "No camera app found", Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            Toast.makeText(this, "No camera app available", Toast.LENGTH_SHORT).show()
        }
    }


    private fun openGallery() {
        val intent = Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
        try {
            galleryLauncher.launch(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "No gallery app found", Toast.LENGTH_SHORT).show()
        }
    }

    private fun extractColors(bitmap: Bitmap?) {
        bitmap ?: return // If bitmap is null, do nothing

        Palette.from(bitmap).generate { palette ->
            palette?.let { p ->
                // Clear previous colors/info
                binding.colorPaletteContainer.removeAllViews() // If you are dynamically adding views
                binding.textViewColorInfo.text = ""


                val swatches = listOfNotNull(
                    p.vibrantSwatch,
                    p.lightVibrantSwatch,
                    p.darkVibrantSwatch,
                    p.mutedSwatch,
                    p.lightMutedSwatch,
                    p.darkMutedSwatch,
                    p.dominantSwatch // Often a good overall representation
                ).distinctBy { it.rgb } // Ensure unique colors

                if (swatches.isEmpty()) {
                    binding.textViewColorInfo.text = "Could not extract prominent colors."
                    // Reset placeholder views to default
                    binding.colorView1.setBackgroundColor(Color.LTGRAY)
                    binding.colorView2.setBackgroundColor(Color.LTGRAY)
                    binding.colorView3.setBackgroundColor(Color.LTGRAY)
                    return@generate
                }


                // Update the static placeholder views
                val colorViews = listOf(binding.colorView1, binding.colorView2, binding.colorView3)
                var colorInfoText = ""

                swatches.take(colorViews.size).forEachIndexed { index, swatch ->
                    colorViews[index].setBackgroundColor(swatch.rgb)
                    colorViews[index].visibility = View.VISIBLE

                    val hexColor = String.format("#%06X", (0xFFFFFF and swatch.rgb))
                    // Try to get swatch name (this is a bit manual)
                    val swatchName = when (swatch) {
                        p.vibrantSwatch -> "Vibrant"
                        p.lightVibrantSwatch -> "Light Vibrant"
                        p.darkVibrantSwatch -> "Dark Vibrant"
                        p.mutedSwatch -> "Muted"
                        p.lightMutedSwatch -> "Light Muted"
                        p.darkMutedSwatch -> "Dark Muted"
                        p.dominantSwatch -> "Dominant"
                        else -> "Color"
                    }
                    colorInfoText += "$swatchName: $hexColor (Population: ${swatch.population})\n"

                    // Make the color view clickable to show more info or copy hex
                    colorViews[index].setOnClickListener {
                        Toast.makeText(this, "$swatchName: $hexColor copied (not really, just showing)", Toast.LENGTH_SHORT).show()
                        // You can implement copying to clipboard here
                    }
                }
                // Hide unused placeholder views
                for (i in swatches.size until colorViews.size) {
                    colorViews[i].visibility = View.GONE
                }

                binding.textViewColorInfo.text = colorInfoText.trim()

            } ?: run {
                binding.textViewColorInfo.text = "Palette generation failed."
                binding.colorView1.setBackgroundColor(Color.LTGRAY)
                binding.colorView2.setBackgroundColor(Color.LTGRAY)
                binding.colorView3.setBackgroundColor(Color.LTGRAY)
            }
        }
    }
}
