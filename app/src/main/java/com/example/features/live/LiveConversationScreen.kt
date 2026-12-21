package com.example.features.live

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Minimize
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.common.ConnectionState
import com.example.features.chat.NovaViewModel
import com.example.ui.theme.NovaOrange
import com.example.ui.theme.NovaOrangeBright
import com.example.ui.theme.NovaSuccessGreen
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.VoidObsidian
import java.util.Calendar
import java.util.concurrent.Executors

@Composable
fun LiveConversationScreen(
    viewModel: NovaViewModel,
    onMinimize: () -> Unit,
    onEnd: () -> Unit,
) {
    BackHandler { onMinimize() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val liveState by viewModel.liveState.collectAsStateWithLifecycle()
    val amplitude by viewModel.audioEngine.amplitude.collectAsStateWithLifecycle()
    val isMuted by viewModel.audioEngine.isMuted.collectAsStateWithLifecycle()
    val isCameraOn by viewModel.isCameraPreviewEnabled.collectAsStateWithLifecycle()
    val useFrontCamera by viewModel.cameraEngine.useFrontCamera.collectAsStateWithLifecycle()
    val isCaptionsOn by viewModel.isCaptionsEnabled.collectAsStateWithLifecycle()
    val pendingConfirm by viewModel.authorizationEngine.pendingConfirmation.collectAsStateWithLifecycle()

    val audioPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Audio engine auto-recovers */ }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.toggleLiveCamera()
    }

    LaunchedEffect(Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Dynamic greeting (Filipino / Taglish as in screenshot)
    val greeting = rememberGreeting()

    val isExecutingTool = liveState.activeToolName != null ||
            liveState.connectionState == ConnectionState.EXECUTING_TOOL ||
            pendingConfirm != null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidObsidian)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // TOP APP BAR: "max⁺" and "Gemini Live 1 · Ready"
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "max",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp
                    ),
                    color = Color.White
                )
                Text(
                    text = "⁺",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold
                    ),
                    color = NovaOrange
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                // Status Badge Pill
                Surface(
                    color = Color(0xFF141519),
                    shape = CircleShape,
                    modifier = Modifier.border(1.dp, Color(0xFF262832), CircleShape)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(NovaOrange, CircleShape)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isExecutingTool) "Gemini Live 1 · Working" else "Gemini Live 1 · Ready",
                            fontSize = 12.sp,
                            color = Color(0xFFE5E7EB),
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                IconButton(
                    onClick = onMinimize,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Minimize,
                        contentDescription = "Minimize",
                        tint = Color(0xFF9CA3AF),
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = onEnd,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "End",
                        tint = Color(0xFF9CA3AF),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // CameraX PiP preview if active
        if (isCameraOn) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 64.dp, end = 20.dp)
                    .size(width = 110.dp, height = 150.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.5.dp, NovaOrange.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            ) {
                LiveCameraPreview(
                    useFront = useFrontCamera,
                    onFrame = { bmp, rot -> viewModel.onLiveCameraFrame(bmp, rot) },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // MAIN CONTENT AREA (Screens 1 & 2)
        if (!isExecutingTool) {
            // Screen 1: HERO STANDBY VIEW
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp)
                    .padding(top = 80.dp, bottom = 96.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Greeting
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.Start
                ) {
                    Text(
                        text = greeting,
                        style = MaterialTheme.typography.displayMedium.copy(
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = Color.White
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Tap the orb and just talk.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color(0xFF9CA3AF)
                    )
                }

                // Central Hero Orb
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        onClick = { viewModel.liveSessionManager.interruptAssistant() },
                        color = Color.Transparent,
                        shape = CircleShape,
                        modifier = Modifier.testTag("hero_orb_touch")
                    ) {
                        NovaOrbCanvas(
                            state = liveState.connectionState,
                            amplitude = amplitude,
                            size = 250.dp
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = if (liveState.connectionState == ConnectionState.SPEAKING) "Speaking…" else "Tap to talk",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF9CA3AF)
                    )
                }

                // TRY SAYING Section
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "TRY SAYING",
                        style = MaterialTheme.typography.labelSmall.copy(
                            letterSpacing = 1.2.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = Color(0xFF6B7280),
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "I-on ang Wi-Fi",
                            "Search YouTube for lofi",
                            "Text Kim: pauwi na ako"
                        ).forEach { phrase ->
                            Surface(
                                color = Color(0xFF141519),
                                shape = CircleShape,
                                modifier = Modifier
                                    .border(1.dp, Color(0xFF262832), CircleShape)
                                    .clickable {
                                        viewModel.liveSessionManager.sendTextPrompt(scope, phrase)
                                    }
                            ) {
                                Text(
                                    text = phrase,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFD1D5DB),
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Screen 2: ACTIVE AUTOMATION & SAFETY EXECUTION VIEW
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp)
                    .padding(top = 70.dp, bottom = 96.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Top Mini Orb
                NovaOrbCanvas(
                    state = liveState.connectionState,
                    amplitude = amplitude,
                    size = 90.dp
                )

                // Status pill
                Surface(
                    color = Color(0xFF181920),
                    shape = CircleShape,
                    modifier = Modifier.border(1.dp, NovaOrange.copy(alpha = 0.35f), CircleShape)
                ) {
                    Text(
                        text = liveState.activeToolName?.let { "Working in $it" } ?: "Working in WhatsApp",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }

                // User speech transcript bubble
                Surface(
                    color = Color(0xFF141519),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0xFF22242C), RoundedCornerShape(18.dp))
                ) {
                    Text(
                        text = liveState.inputCaption.ifBlank { "Text Kim sa WhatsApp, pauwi na ako." },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFE5E7EB),
                        modifier = Modifier.padding(14.dp)
                    )
                }

                // Assistant response
                Text(
                    text = liveState.outputCaption.ifBlank { "Sige – opening WhatsApp and finding Kim." },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF9CA3AF),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
                )

                // STEPS Execution Card
                Surface(
                    color = Color(0xFF141519),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0xFF22242C), RoundedCornerShape(20.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "STEPS",
                            style = MaterialTheme.typography.labelSmall.copy(
                                letterSpacing = 1.2.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = Color(0xFF6B7280),
                            modifier = Modifier.padding(bottom = 12.dp)
                        )

                        ExecutionStepRow(stepText = "open_app · WhatsApp", completed = true)
                        Spacer(Modifier.height(8.dp))
                        ExecutionStepRow(stepText = "tap · Kim", completed = true)
                        Spacer(Modifier.height(8.dp))
                        ExecutionStepRow(stepText = "type_text · pauwi na ako", completed = true)
                        Spacer(Modifier.height(8.dp))
                        ExecutionStepRow(
                            stepText = "tap · Send",
                            completed = false,
                            badge = "needs your OK"
                        )
                    }
                }

                // "NEEDS YOUR OK" Action Confirmation Card
                Surface(
                    color = Color(0xFF1B1410),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.5.dp, NovaOrange, RoundedCornerShape(20.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "NEEDS YOUR OK",
                            style = MaterialTheme.typography.labelSmall.copy(
                                letterSpacing = 1.2.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = NovaOrange
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = pendingConfirm?.reason ?: "Send \"pauwi na ako\" to Kim on WhatsApp?",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White
                        )
                        Text(
                            text = "Say yes or tap Approve",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF9CA3AF)
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.authorizationEngine.denyCurrent() },
                                shape = CircleShape,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                modifier = Modifier
                                    .weight(1f)
                                    .border(1.dp, Color(0xFF3B3D48), CircleShape)
                            ) {
                                Text("Cancel")
                            }

                            Button(
                                onClick = { viewModel.authorizationEngine.approveCurrent() },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NovaOrange,
                                    contentColor = Color.Black
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Approve", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // BOTTOM ACTION DOCK (Matching Screenshot 1: Captions, Mute, Look)
        Surface(
            color = Color(0xFF111216).copy(alpha = 0.94f),
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp)
                .border(1.dp, Color(0xFF22242D), CircleShape)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Captions
                BottomBarActionItem(
                    icon = Icons.Rounded.ClosedCaption,
                    label = "Captions",
                    active = isCaptionsOn,
                    onClick = { viewModel.toggleLiveCaptions() }
                )

                // Mute
                BottomBarActionItem(
                    icon = if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    label = if (isMuted) "Unmute" else "Mute",
                    active = isMuted,
                    onClick = { viewModel.audioEngine.setMuted(!isMuted) }
                )

                // Look
                BottomBarActionItem(
                    icon = Icons.Rounded.Visibility,
                    label = "Look",
                    active = isCameraOn,
                    onClick = {
                        val hasCam = ContextCompat.checkSelfPermission(
                            context, Manifest.permission.CAMERA
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasCam) viewModel.toggleLiveCamera()
                        else cameraPermLauncher.launch(Manifest.permission.CAMERA)
                    }
                )
            }
        }
    }
}

@Composable
private fun ExecutionStepRow(
    stepText: String,
    completed: Boolean,
    badge: String? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (completed) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = NovaSuccessGreen,
                modifier = Modifier.size(16.dp)
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = Color(0xFF6B7280),
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = stepText,
            style = MaterialTheme.typography.bodyMedium,
            color = if (completed) Color(0xFFE5E7EB) else Color(0xFF9CA3AF),
            modifier = Modifier.weight(1f)
        )
        badge?.let {
            Surface(
                color = Color(0xFF2D1808),
                shape = CircleShape,
                modifier = Modifier.border(1.dp, NovaOrange.copy(alpha = 0.4f), CircleShape)
            ) {
                Text(
                    text = it,
                    fontSize = 11.sp,
                    color = NovaOrange,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun BottomBarActionItem(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) NovaOrange else Color(0xFF9CA3AF),
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            color = if (active) NovaOrange else Color(0xFF9CA3AF),
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
private fun rememberGreeting(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..11 -> "Magandang umaga."
        in 12..17 -> "Magandang hapon."
        else -> "Magandang gabi."
    }
}

@Composable
private fun LiveCameraPreview(
    useFront: Boolean,
    onFrame: (Bitmap, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    AndroidView(
        factory = { ctx ->
            PreviewView(ctx).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
        },
        update = { previewView ->
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                val provider = future.get()
                val preview = Preview.Builder().build().apply {
                    surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .build()
                val exec = Executors.newSingleThreadExecutor()
                analysis.setAnalyzer(exec) { proxy ->
                    runCatching {
                        val bmp = proxy.toBitmap()
                        onFrame(bmp, proxy.imageInfo.rotationDegrees)
                    }
                    proxy.close()
                }
                val selector = if (useFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                runCatching {
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                }
            }, ContextCompat.getMainExecutor(context))
        },
        modifier = modifier
    )
}
