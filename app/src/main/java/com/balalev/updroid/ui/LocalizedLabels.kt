package com.balalev.updroid.ui

import androidx.annotation.StringRes
import com.balalev.updroid.R
import com.balalev.updroid.domain.model.BackgroundInterval
import com.balalev.updroid.domain.model.SourceId
import com.balalev.updroid.domain.model.ThemeMode

@StringRes
fun SourceId.descriptionRes(): Int = when (this) {
    SourceId.FDROID -> R.string.source_desc_fdroid
    SourceId.IZZY_ON_DROID -> R.string.source_desc_izzy
    SourceId.GITHUB -> R.string.source_desc_github
    SourceId.GITLAB -> R.string.source_desc_gitlab
    SourceId.APTOIDE -> R.string.source_desc_aptoide
    SourceId.APKPURE -> R.string.source_desc_apkpure
    SourceId.APKMIRROR -> R.string.source_desc_apkmirror
}

@StringRes
fun ThemeMode.labelRes(): Int = when (this) {
    ThemeMode.SYSTEM -> R.string.theme_system
    ThemeMode.LIGHT -> R.string.theme_light
    ThemeMode.DARK -> R.string.theme_dark
}

@StringRes
fun BackgroundInterval.labelRes(): Int = when (this) {
    BackgroundInterval.OFF -> R.string.interval_off
    BackgroundInterval.HOURS_6 -> R.string.interval_6h
    BackgroundInterval.HOURS_12 -> R.string.interval_12h
    BackgroundInterval.HOURS_24 -> R.string.interval_24h
}
