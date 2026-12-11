package org.calmaphone.app.core.contracts

import java.io.File

interface IAppInstaller {
    suspend fun installApk(apkFile: File): Result<Unit>
}
