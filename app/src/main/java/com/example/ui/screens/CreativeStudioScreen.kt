package com.example.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.audio.ImageMediaHelper
import com.example.ui.ImageStudioUiState
import com.example.ui.components.PillTone
import com.example.ui.components.SaaSCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.StatusDanger
import com.google.firebase.ai.type.AspectRatio

private enum class RatioOption(val label: String, val ratio: AspectRatio) {
    HERO_16_9("16:9 Hero", AspectRatio.LANDSCAPE_16x9),
    SQUARE_1_1("1:1 Square", AspectRatio.SQUARE_1x1),
    MOBILE_9_16("9:16 Mobile", AspectRatio.PORTRAIT_9x16),
    CARD_4_3("4:3 Card", AspectRatio.LANDSCAPE_4x3),
    PORTRAIT_3_4("3:4 Portrait", AspectRatio.PORTRAIT_3x4),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreativeStudioScreen(
    initialPrompt: String,
    imageState: ImageStudioUiState,
    onGenerateImage: (String, AspectRatio) -> Unit,
    onEditImage: (Bitmap, String, AspectRatio) -> Unit,
    onReset: () -> Unit,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current

    var promptText by remember(initialPrompt) { mutableStateOf(initialPrompt) }
    var selectedRatio by remember { mutableStateOf(RatioOption.HERO_16_9) }
    var referenceBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            ImageMediaHelper.decodeScaledBitmap(context, uri)
                .onSuccess { bmp ->
                    referenceBitmap = bmp
                    onShowMessage("Reference image loaded for editing.")
                }
                .onFailure { err ->
                    onShowMessage(err.localizedMessage ?: "Failed to load selected image.")
                }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Agency Creative Studio") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (imageState !is ImageStudioUiState.Idle) {
                        IconButton(onClick = onReset) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear result")
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Website Concept & Brand Asset Studio",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        StatusPill("Nano Banana 2.1", PillTone.ACCENT)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Create client hero banners, landing page visual concepts, or upload a client photo to restyle and edit.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Quick concept starter chips
            item {
                val quickPrompts = listOf(
                    "Modern hero banner for an artisan bakery website with warm editorial lighting and clean typography space",
                    "Minimalist SaaS fintech dashboard mockup on a sleek laptop sitting on a slate desk",
                    "Clean luxury dental clinic website hero visual with bright architectural tones",
                    "Bold eco-solar energy landing page hero graphic with subtle geometric depth",
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Quick Agency Concept Starters",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("Bakery Hero", "Fintech Mockup", "Dental Clinic", "Solar Landing").forEachIndexed { idx, label ->
                            FilterChip(
                                selected = promptText == quickPrompts[idx],
                                onClick = { promptText = quickPrompts[idx] },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            }

            // Aspect ratio picker
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Output Aspect Ratio",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RatioOption.entries.forEach { opt ->
                            FilterChip(
                                selected = selectedRatio == opt,
                                onClick = { selectedRatio = opt },
                                label = { Text(opt.label) },
                            )
                        }
                    }
                }
            }

            // Optional reference image for editing (Photo Picker)
            item {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (referenceBitmap == null) "Reference Image (Optional — Edit Mode)" else "Reference Image Loaded (Edit Mode)",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                if (referenceBitmap == null) {
                                    "Pick a client photo via Android Photo Picker to edit or restyle it."
                                } else {
                                    "Your prompt will edit and transform this image."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (referenceBitmap == null) {
                            OutlinedButton(
                                onClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier.testTag("studio_pick_image_btn"),
                            ) {
                                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pick Photo")
                            }
                        } else {
                            OutlinedButton(onClick = { referenceBitmap = null }) {
                                Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Remove")
                            }
                        }
                    }

                    referenceBitmap?.let { bmp ->
                        Spacer(Modifier.height(10.dp))
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Selected reference image for editing",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(RoundedCornerShape(10.dp)),
                            contentScale = ContentScale.Crop,
                        )
                    }
                }
            }

            // Prompt input & generate/edit button
            item {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = promptText,
                        onValueChange = { promptText = it },
                        label = {
                            Text(
                                if (referenceBitmap == null) "Describe the visual asset to create *"
                                else "Describe how to edit this image *"
                            )
                        },
                        minLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("studio_prompt_input"),
                    )
                    Spacer(Modifier.height(12.dp))
                    val isLoading = imageState is ImageStudioUiState.Loading
                    Button(
                        onClick = {
                            val bmp = referenceBitmap
                            if (bmp != null) {
                                onEditImage(bmp, promptText, selectedRatio.ratio)
                            } else {
                                onGenerateImage(promptText, selectedRatio.ratio)
                            }
                        },
                        enabled = promptText.isNotBlank() && !isLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("studio_generate_btn"),
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Synthesizing (30-60s)...")
                        } else {
                            Icon(
                                if (referenceBitmap == null) Icons.Filled.AutoAwesome else Icons.Filled.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (referenceBitmap == null) "Create Concept Visual" else "Edit Image with AI")
                        }
                    }
                }
            }

            // Output Preview / Loading / Error State
            item {
                when (imageState) {
                    is ImageStudioUiState.Idle -> {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    Icons.Filled.Image,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp),
                                )
                                Text(
                                    "Your generated or edited concept image will appear here.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    is ImageStudioUiState.Loading -> {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator()
                                    Text(
                                        "Generating high-resolution artwork (typically 30–60s)...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    is ImageStudioUiState.Error -> {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = StatusDanger.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, StatusDanger.copy(alpha = 0.45f)),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    "Image Generation Failed",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = StatusDanger,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    imageState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StatusDanger,
                                )
                            }
                        }
                    }
                    is ImageStudioUiState.Success -> {
                        SaaSCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Generated Result", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(8.dp))
                            Image(
                                bitmap = imageState.bitmap.asImageBitmap(),
                                contentDescription = "Generated concept image for ${imageState.prompt}",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp)),
                                contentScale = ContentScale.Fit,
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        referenceBitmap = imageState.bitmap
                                        promptText = ""
                                        onShowMessage("Loaded result as reference image for further editing.")
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Refine")
                                }
                                OutlinedButton(
                                    onClick = {
                                        ImageMediaHelper.savePngToGallery(
                                            context,
                                            imageState.bitmap,
                                            "agency_concept_${System.currentTimeMillis()}",
                                        ).onSuccess(onShowMessage)
                                            .onFailure { err ->
                                                onShowMessage(err.localizedMessage ?: "Failed to save image.")
                                            }
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Save")
                                }
                                Button(
                                    onClick = {
                                        ImageMediaHelper.createShareablePngUri(context, imageState.bitmap)
                                            .onSuccess { uri ->
                                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "image/png"
                                                    putExtra(Intent.EXTRA_STREAM, uri)
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                runCatching {
                                                    context.startActivity(Intent.createChooser(shareIntent, "Share Client Concept"))
                                                }
                                            }
                                            .onFailure { err ->
                                                onShowMessage(err.localizedMessage ?: "Failed to share image.")
                                            }
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Share")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
