package com.plush.sharkvideo

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.plush.extractor.DouyinExtractor
import com.plush.sharkvideo.databinding.ActivityMainBinding


class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var videoAdapter: VideoAdapter
    private val extractor = DouyinExtractor()
    private var lastExtractedUrl: String? = null

    private val requestPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted: Boolean ->
        if (isGranted) {
            loadVideos()
        } else {
            Toast.makeText(this, "Permission denied to read videos", Toast.LENGTH_SHORT)
                .show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        setupRecyclerView()
        setupExtractor()
        checkPermissionsAndLoadVideos()
    }

    private fun setupExtractor() {
        binding.btnExtract.setOnClickListener {
            val text = binding.etLink.text.toString()
            if (text.isBlank()) {
                Toast.makeText(this, "请输入内容", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            binding.btnExtract.isEnabled = false
            binding.btnDownload.isEnabled = false
            extractor.extractVideoUrl(text) { result ->
                runOnUiThread {
                    binding.btnExtract.isEnabled = true
                    if (result != null) {
                        lastExtractedUrl = result
                        binding.btnDownload.isEnabled = true
                        Toast.makeText(this, "解析成功", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "解析失败", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        binding.btnDownload.setOnClickListener {
            val url = lastExtractedUrl ?: return@setOnClickListener
            binding.btnDownload.isEnabled = false
            binding.pbDownload.visibility = View.VISIBLE
            binding.pbDownload.progress = 0

            extractor.downloadVideo(this, url, object : DouyinExtractor.DownloadCallback {
                override fun onProgress(progress: Int) {
                    runOnUiThread {
                        binding.pbDownload.progress = progress
                    }
                }

                override fun onSuccess(uri: Uri?) {
                    runOnUiThread {
                        binding.btnDownload.isEnabled = true
                        binding.pbDownload.visibility = View.GONE
                        Toast.makeText(this@MainActivity, "下载成功并已保存到相册", Toast.LENGTH_LONG).show()
                        loadVideos() // 刷新列表
                    }
                }

                override fun onFailure(e: Exception) {
                    runOnUiThread {
                        binding.btnDownload.isEnabled = true
                        binding.pbDownload.visibility = View.GONE
                        Toast.makeText(this@MainActivity, "下载失败: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            })
        }
    }

    private fun setupRecyclerView() {
        videoAdapter = VideoAdapter(emptyList()) { video ->
            val intent = Intent(this, PlayerActivity::class.java).apply {
                putExtra("video_uri", video.uri.toString())
                putExtra("video_name", video.name)
            }
            startActivity(intent)
        }
        binding.rvVideos.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = videoAdapter
        }
    }

    private fun checkPermissionsAndLoadVideos() {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

        when {
            ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED -> {
                loadVideos()
            }

            else -> {
                requestPermissionLauncher.launch(permission)
            }
        }
    }

    private fun loadVideos() {
        val videoList = mutableListOf<VideoItem>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val projection = mutableListOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projection.add(MediaStore.Video.Media.IS_PENDING)
        }

        val selection = mutableListOf("${MediaStore.Video.Media.SIZE} > 0")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            selection.add("${MediaStore.Video.Media.IS_PENDING} = 0")
        }

        val query = contentResolver.query(
            collection,
            projection.toTypedArray(),
            selection.joinToString(" AND "),
            null,
            "${MediaStore.Video.Media.DATE_ADDED} DESC"
        )

        query?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idColumn)
                val name = cursor.getString(nameColumn)
                val duration = cursor.getLong(durationColumn)
                val size = cursor.getLong(sizeColumn)
                val contentUri = ContentUris.withAppendedId(collection, id)

                videoList.add(VideoItem(id, name, duration, size, contentUri))
            }
        }
        videoAdapter.updateVideos(videoList)
    }
}