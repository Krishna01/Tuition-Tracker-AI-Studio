package com.example

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.example.auth.findActivity
import com.example.ui.AppSecondaryButton
import com.example.ui.AppShapes
import com.example.ui.AppSpacing
import com.example.ui.AppTextButton
import java.util.Locale

data class AppLanguage(val tag: String, val nativeName: String)

object LocaleHelper {
    private const val PREFS = "app_locale_prefs"
    private const val KEY_LANG = "selected_language"

    val supported: List<AppLanguage> = listOf(
        AppLanguage("en", "English"),
        AppLanguage("hi", "हिन्दी"),
        AppLanguage("te", "తెలుగు")
    )

    fun savedTag(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_LANG, null)
        if (saved != null && supported.any { it.tag == saved }) return saved
        val sys = if (Build.VERSION.SDK_INT >= 33) {
            val appLocales = context.getSystemService(LocaleManager::class.java)?.applicationLocales
            appLocales?.takeIf { !it.isEmpty }?.get(0)?.language
        } else {
            null
        } ?: Locale.getDefault().language
        return supported.firstOrNull { it.tag == sys }?.tag ?: "en"
    }

    fun currentLanguage(context: Context): AppLanguage {
        val tag = savedTag(context)
        return supported.firstOrNull { it.tag == tag } ?: supported.first()
    }

    fun wrapContext(base: Context): Context {
        val tag = savedTag(base)
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }

    fun applyLanguage(context: Context, tag: String) {
        val valid = supported.firstOrNull { it.tag == tag }?.tag ?: "en"
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(KEY_LANG, valid) }
        val locale = Locale.forLanguageTag(valid)
        Locale.setDefault(locale)
        if (Build.VERSION.SDK_INT >= 33) {
            context.getSystemService(LocaleManager::class.java)?.applicationLocales =
                LocaleList.forLanguageTags(valid)
        }
        val activity: Activity? = context.findActivity()
        activity?.recreate()
    }
}

@Composable
fun LanguageChipButton(
    onClick: () -> Unit,
    currentLabel: String,
    modifier: Modifier = Modifier
) {
    AppSecondaryButton(
        text = currentLabel,
        onClick = onClick,
        icon = Icons.Outlined.Language,
        modifier = modifier
    )
}

@Composable
fun LanguagePickerDialog(
    currentTag: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = AppShapes.dialog,
        title = { Text(stringResource(R.string.language_choose), style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column {
                LocaleHelper.supported.forEach { lang ->
                    val selected = lang.tag == currentTag
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = AppSpacing.touchTarget)
                            .clickable { onSelect(lang.tag) }
                            .padding(vertical = AppSpacing.xs),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected, onClick = { onSelect(lang.tag) })
                        Spacer(Modifier.width(AppSpacing.sm))
                        Text(
                            text = lang.nativeName,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                        if (selected) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = stringResource(R.string.common_selected),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            AppTextButton(
                text = stringResource(R.string.common_close),
                onClick = onDismiss
            )
        }
    )
}
