package com.mediaflow.app

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/**
 * Application entry point enabling Hilt dependency injection across MediaFlow.
 */
@HiltAndroidApp
class MediaFlowApp : Application()
