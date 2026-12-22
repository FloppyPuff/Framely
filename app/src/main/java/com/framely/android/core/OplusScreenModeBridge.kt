package com.framely.android.core

import android.annotation.SuppressLint
import android.os.IBinder
import android.os.Parcel
import android.util.Log

/**
 * Direct zero-permission Binder bridge to ColorOS 17 `oplusscreenmode`.
 *
 * Resolves transaction IDs dynamically from the device's own `IOplusScreenMode$Stub`
 * and falls back to the verified PMW110 ColorOS 17.0.2 table if hidden-API reflection is blocked.
 */
object OplusScreenModeBridge {
    private const val TAG = "FindX10HzBridge"

    data class CallResult(
        val ok: Boolean,
        val method: String,
        val txCode: Int,
        val detail: String,
    )

    @Volatile
    private var resolvedCodes: Map<String, Int>? = null

    @SuppressLint("PrivateApi")
    private fun getServiceBinder(): IBinder? = try {
        val sm = Class.forName("android.os.ServiceManager")
        sm.getMethod("getService", String::class.java)
            .invoke(null, FindX10Profile.SERVICE_NAME) as? IBinder
    } catch (t: Throwable) {
        Log.w(TAG, "ServiceManager.getService failed: ${t.message}")
        null
    }

    fun isServiceAvailable(): Boolean {
        val binder = getServiceBinder()
        return binder != null && binder.isBinderAlive
    }

    @SuppressLint("PrivateApi")
    fun resolveTransactionTable(): Map<String, Int> {
        resolvedCodes?.let { return it }
        val table = linkedMapOf<String, Int>()
        try {
            val stub = Class.forName("${FindX10Profile.INTERFACE_DESCRIPTOR}\$Stub")
            for (field in stub.declaredFields) {
                if (field.name.startsWith("TRANSACTION_") && field.type == Int::class.javaPrimitiveType) {
                    runCatching {
                        field.isAccessible = true
                        val methodName = field.name.removePrefix("TRANSACTION_")
                        table[methodName] = field.getInt(null)
                    }
                }
            }
        } catch (t: Throwable) {
            Log.i(TAG, "Stub reflection fallback to PMW110 defaults: ${t.message}")
        }
        resolvedCodes = table
        return table
    }

    fun txCode(methodName: String, fallback: Int): Int {
        return resolveTransactionTable()[methodName] ?: fallback
    }

    /**
     * Priority 70 (zero-background persistent): requestMemcRefreshRate(boolean open, int rateId) -> boolean
     */
    fun requestFriendly70(open: Boolean, rateId: Int): CallResult {
        val code = txCode("requestMemcRefreshRate", FindX10Profile.FALLBACK_TX_REQUEST_MEMC)
        return transactBool(
            method = "requestMemcRefreshRate",
            code = code,
            write = { p ->
                p.writeInt(if (open) 1 else 0)
                p.writeInt(if (open) rateId else 0)
            },
        )
    }

    /**
     * Priority 70 (token-bound or tokenless): requestRefreshRateWithToken(boolean open, int rateId, IBinder? token) -> boolean
     * Passing `token = null` registers a persistent vote without binding a DeathRecipient.
     */
    fun requestFriendlyToken70(open: Boolean, rateId: Int, token: IBinder? = null): CallResult {
        val code = txCode("requestRefreshRateWithToken", FindX10Profile.FALLBACK_TX_REQUEST_RATE_TOKEN)
        return transactBool(
            method = "requestRefreshRateWithToken",
            code = code,
            write = { p ->
                p.writeInt(if (open) 1 else 0)
                p.writeInt(if (open) rateId else 0)
                p.writeStrongBinder(token)
            },
        )
    }

    /**
     * Priority 140 (Strong Lock): enterPSModeOnRateWithToken(boolean enter, int rateId, IBinder? token) -> void
     * Passing `token = null` skips DeathRecipient.relink in OplusRefreshRatePolicyImpl, so the 140 vote
     * persists across process death with zero background service or notification.
     */
    fun requestStrong140(enter: Boolean, rateId: Int, token: IBinder? = null): CallResult {
        val code = txCode("enterPSModeOnRateWithToken", FindX10Profile.FALLBACK_TX_ENTER_PS_RATE_TOKEN)
        return transactVoid(
            method = "enterPSModeOnRateWithToken",
            code = code,
            write = { p ->
                p.writeInt(if (enter) 1 else 0)
                p.writeInt(if (enter) rateId else 0)
                p.writeStrongBinder(token)
            },
        )
    }

    /**
     * Priority 150 (Ultra-Strong Lock): requestNearFlashWithToken(boolean enter, int rateId, IBinder? token) -> boolean
     * Passing `token = null` skips DeathRecipient.relink in OplusRefreshRatePolicyImpl.
     */
    fun requestUltra150(enter: Boolean, rateId: Int, token: IBinder? = null): CallResult {
        val code = txCode("requestNearFlashWithToken", FindX10Profile.FALLBACK_TX_REQUEST_NEAR_FLASH_TOKEN)
        return transactBool(
            method = "requestNearFlashWithToken",
            code = code,
            write = { p ->
                p.writeInt(if (enter) 1 else 0)
                p.writeInt(if (enter) rateId else 0)
                p.writeStrongBinder(token)
            },
        )
    }

    /**
     * Per-package pin: requestGameRefreshRate(String pkg, int rateId) -> boolean.
     * Pass rateId = 0 to release.
     */
    fun requestPerAppRate(packageName: String, rateId: Int): CallResult {
        if (packageName.isBlank()) {
            return CallResult(false, "requestGameRefreshRate", FindX10Profile.FALLBACK_TX_REQUEST_GAME, "空包名")
        }
        val code = txCode("requestGameRefreshRate", FindX10Profile.FALLBACK_TX_REQUEST_GAME)
        return transactBool(
            method = "requestGameRefreshRate",
            code = code,
            write = { p ->
                p.writeString(packageName)
                p.writeInt(rateId)
            },
        )
    }

    /**
     * Releases every global lock channel cleanly so zero stale votes remain.
     * Passing a non-null `token` also triggers DeathRecipient.unlinkDeath() on server-side slots 70/140.
     */
    fun releaseAllGlobal(token: IBinder? = null): List<CallResult> {
        val results = mutableListOf<CallResult>()
        results += requestFriendly70(open = false, rateId = 0)
        results += requestFriendlyToken70(open = false, rateId = 0, token = token)
        results += requestStrong140(enter = false, rateId = 0, token = token)
        results += requestUltra150(enter = false, rateId = 0, token = token)
        return results
    }

    private inline fun transactBool(
        method: String,
        code: Int,
        write: (Parcel) -> Unit,
    ): CallResult {
        val binder = getServiceBinder()
            ?: return CallResult(false, method, code, "未找到 oplusscreenmode 服务")
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(FindX10Profile.INTERFACE_DESCRIPTOR)
            write(data)
            val sent = binder.transact(code, data, reply, 0)
            if (!sent) {
                return CallResult(false, method, code, "Binder transact 返回 false")
            }
            reply.readException()
            val accepted = if (reply.dataAvail() >= 4) reply.readInt() != 0 else true
            CallResult(
                ok = accepted,
                method = method,
                txCode = code,
                detail = if (accepted) "已受理 (tx=$code)" else "服务端返回 false (tx=$code)",
            )
        } catch (t: Throwable) {
            Log.w(TAG, "$method (tx=$code) failed: ${t.javaClass.simpleName}: ${t.message}")
            CallResult(false, method, code, "${t.javaClass.simpleName}: ${t.message ?: "异常"}")
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private inline fun transactVoid(
        method: String,
        code: Int,
        write: (Parcel) -> Unit,
    ): CallResult {
        val binder = getServiceBinder()
            ?: return CallResult(false, method, code, "未找到 oplusscreenmode 服务")
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(FindX10Profile.INTERFACE_DESCRIPTOR)
            write(data)
            val sent = binder.transact(code, data, reply, 0)
            if (!sent) {
                return CallResult(false, method, code, "Binder transact 返回 false")
            }
            reply.readException()
            CallResult(true, method, code, "已受理 (void, tx=$code)")
        } catch (t: Throwable) {
            Log.w(TAG, "$method (tx=$code) failed: ${t.javaClass.simpleName}: ${t.message}")
            CallResult(false, method, code, "${t.javaClass.simpleName}: ${t.message ?: "异常"}")
        } finally {
            data.recycle()
            reply.recycle()
        }
    }
}
