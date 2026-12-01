package pro.irenica.glass.shared.apps

import java.io.Serializable

class AppData @JvmOverloads constructor(
    @JvmField val packageName: String,
    @JvmField val label: String,
    @JvmField val versionName: String,
    @JvmField val versionCode: Long,
    @JvmField val launchable: Boolean,
    @JvmField val systemApp: Boolean = false
) : Serializable

class AppInstallReady(
    @JvmField val requestId: String,
    @JvmField val success: Boolean,
    uploadUrl: String?,
    message: String?
) : Serializable {
    @JvmField val uploadUrl: String = uploadUrl.orEmpty()
    @JvmField val message: String = message.orEmpty()
}

class AppInstallRequest(
    @JvmField val requestId: String,
    @JvmField val fileName: String,
    @JvmField val size: Long,
    @JvmField val sha256: String
) : Serializable

class AppLaunchRequest(@JvmField val packageName: String) : Serializable

class AppListRequest(@JvmField val requestedAt: Long) : Serializable

class AppListResponse(apps: Array<AppData>?, @JvmField val error: String?) : Serializable {
    @JvmField val apps: Array<AppData> = apps ?: emptyArray()
}

class AppOperationResult(
    @JvmField val packageName: String,
    @JvmField val success: Boolean,
    message: String?
) : Serializable {
    @JvmField val message: String = message.orEmpty()
}

class AppUninstallRequest(@JvmField val packageName: String) : Serializable

object AppsAPI {
    const val ID = "apps"
}
