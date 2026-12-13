package com.personalhub.hermesclient.ui.chat

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.personalhub.hermesclient.R
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

private val presets = listOf(
    R.drawable.agent_01 to "文秘",
    R.drawable.agent_02 to "商务",
    R.drawable.agent_03 to "工程",
    R.drawable.agent_04 to "家庭",
    R.drawable.agent_05 to "学者",
    R.drawable.agent_06 to "研究",
    R.drawable.agent_07 to "写作",
    R.drawable.agent_08 to "数据",
    R.drawable.agent_09 to "设计",
    R.drawable.agent_10 to "日程",
    R.drawable.agent_11 to "翻译",
    R.drawable.agent_12 to "财务",
    R.drawable.agent_13 to "法律",
    R.drawable.agent_14 to "健康",
    R.drawable.agent_15 to "旅行",
    R.drawable.agent_16 to "音乐",
    R.drawable.agent_17 to "摄影",
    R.drawable.agent_18 to "归档",
    R.drawable.agent_19 to "沟通",
    R.drawable.agent_20 to "灵感"
)

internal fun avatarBitmap(bytes: ByteArray): Bitmap {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    val edge = maxOf(opts.outHeight, opts.outWidth)
    require(edge in 1..16384 && minOf(opts.outWidth,opts.outHeight) > 0) { "图片无效或尺寸过大" }
    val sample = (edge / 512).coerceAtLeast(1)
    val pic = if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSampleSize(sample)
        }
    } else {
        opts.inJustDecodeBounds = false
        opts.inSampleSize = Integer.highestOneBit(sample)
        requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts))
    }
    val n = minOf(pic.width, pic.height)
    val square = Bitmap.createBitmap(pic, (pic.width-n)/2, (pic.height-n)/2, n, n)
    return Bitmap.createScaledBitmap(square, 256, 256, true)
}

internal fun Bitmap.avatarUrl(): String {
    val out = ByteArrayOutputStream()
    check(compress(Bitmap.CompressFormat.PNG, 100, out))
    return "data:image/png;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}

@Composable
internal fun AgentFace(image: Bitmap?, name: String, modifier: Modifier) {
    val shape = modifier.clip(CircleShape)
    if (image == null) Image(painterResource(presets[Math.floorMod(name.hashCode(),presets.size)].first), null, shape)
    else Image(image.asImageBitmap(), null, shape, contentScale = ContentScale.Crop)
}

@Composable
internal fun AvatarPicker(image: Bitmap?, name: String, enabled: Boolean, change: (Bitmap?) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                val bitmap = withContext(Dispatchers.IO) {
                    requireNotNull(ctx.contentResolver.openInputStream(uri)).use { input ->
                        val out = ByteArrayOutputStream()
                        val buffer = ByteArray(16384)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            require(out.size() + count <= 15 * 1024 * 1024)
                            out.write(buffer, 0, count)
                        }
                        avatarBitmap(out.toByteArray())
                    }
                }
                change(bitmap)
                problem = ""
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { problem = "图片读取失败，请选择 15 MB 以内的常见图片" }
            finally { busy = false }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        AgentFace(image,name,Modifier.size(56.dp))
        TextButton(onClick = { pick.launch(arrayOf("image/*")) }, enabled = enabled && !busy) {
            Text(if (busy) "处理中…" else "从手机选择")
        }
        TextButton(onClick = { change(null) }, enabled = enabled && !busy && image != null) { Text("清除") }
    }
    Text("PNG、JPEG、WebP、GIF 等，居中裁成方形。保存时上传静态头像。", style = MaterialTheme.typography.bodySmall)
    if (problem.isNotBlank()) Text(problem, color = MaterialTheme.colorScheme.error)
    presets.chunked(5).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            row.forEach { (res, title) ->
                Column(Modifier.weight(1f).clickable(enabled = enabled && !busy) {
                    change(BitmapFactory.decodeResource(ctx.resources, res))
                    problem = ""
                }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(painterResource(res), null, Modifier.size(38.dp))
                    Text(title, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
