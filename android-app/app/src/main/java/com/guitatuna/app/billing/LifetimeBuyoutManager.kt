package com.guitatuna.app.billing

import java.io.File
import java.security.MessageDigest
import java.util.Locale

/**
 * 终身买断管理器（纯 JVM 可测，零 INTERNET 权限、零 Play Billing 依赖）。
 *
 * 分层：
 * - [BillingGateway]：权益快照加载 + 本地离线许可证持久化抽象，未来 Play Billing / 渠道包各实现一个；
 * - [OfflineFreeGateway]：默认离线实现，始终返回 FREE 快照，支持本地已签名离线许可证
 *   收据的占位校验格式（v1）与原子落盘；
 * - [LifetimeBuyoutManager]：对外的薄门面（报价解析、快照加载、收据保存）。
 *
 * 离线收据占位格式（v1，单文件 `license.dat`，位于 baseDir/billing/ 下）：
 * ```
 * DAISHU-LIC/v1
 * productId=<sku>
 * tokenHash=<sha256Hex(token)>
 * issuedAt=<epochMillis>
 * ```
 * 后续接入真实签名校验时只需替换 [OfflineFreeGateway.verifyToken]，存储格式保持不变。
 */
interface BillingGateway {
    /** 加载当前权益快照；无任何持久化状态时应返回 FREE 默认快照。 */
    fun loadSnapshot(): EntitlementSnapshot

    /**
     * 校验一次性买断令牌并原子落盘本地收据。
     * 返回校验通过后的 PRO 快照；令牌非法时抛 [IllegalArgumentException]。
     */
    fun verifyAndPersistLicense(baseDir: File, token: String, productId: String): EntitlementSnapshot
}

class OfflineFreeGateway : BillingGateway {

    override fun loadSnapshot(): EntitlementSnapshot {
        val receipt = readReceipt(defaultBaseDir())
        if (receipt != null && receipt.isStructureValid()) {
            return EntitlementSnapshot(
                tier = PlanTier.PRO,
                activeProductId = receipt.productId
            )
        }
        return EntitlementSnapshot(tier = PlanTier.FREE)
    }

    override fun verifyAndPersistLicense(baseDir: File, token: String, productId: String): EntitlementSnapshot {
        val sku = productId.trim()
        require(sku.isNotEmpty()) { "productId must not be blank" }
        require(token.isNotBlank()) { "license token must not be blank" }
        require(token.length >= OFFLINE_TOKEN_MIN_LENGTH) {
            "license token too short for v1 placeholder format"
        }

        val receipt = OfflineLicenseReceipt(
            productId = sku,
            tokenHash = sha256Hex(token),
            issuedAtEpochMs = System.currentTimeMillis()
        )
        val snapshot = EntitlementSnapshot(
            tier = PlanTier.PRO,
            activeProductId = sku
        )
        writeReceiptAtomic(baseDir, receipt)
        return snapshot
    }

    internal fun readReceipt(baseDir: File): OfflineLicenseReceipt? {
        val file = receiptFile(baseDir)
        if (!file.isFile) return null
        return runCatching {
            val lines = file.readLines(Charsets.UTF_8)
            if (lines.firstOrNull()?.trim() != RECEIPT_MAGIC_V1) return null
            var productId: String? = null
            var tokenHash: String? = null
            var issuedAt: Long = 0L
            for (line in lines.drop(1)) {
                val idx = line.indexOf('=')
                if (idx <= 0) continue
                when (line.substring(0, idx).trim()) {
                    "productId" -> productId = line.substring(idx + 1).trim()
                    "tokenHash" -> tokenHash = line.substring(idx + 1).trim()
                    "issuedAt" -> issuedAt = line.substring(idx + 1).trim().toLongOrNull() ?: 0L
                }
            }
            OfflineLicenseReceipt(productId ?: return null, tokenHash ?: return null, issuedAt)
        }.getOrNull()
    }

    internal fun writeReceiptAtomic(baseDir: File, receipt: OfflineLicenseReceipt) {
        val target = receiptFile(baseDir)
        val parent = target.parentFile ?: throw IllegalStateException("invalid receipt path")
        if (!parent.exists() && !parent.mkdirs()) {
            throw IllegalStateException("cannot create billing dir: $parent")
        }
        val tmp = File(parent, target.name + ".tmp")
        tmp.writeText(receipt.serialize(), Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            tmp.delete()
            throw IllegalStateException("atomic rename failed for $target")
        }
    }

    private fun receiptFile(baseDir: File): File = File(File(baseDir, "billing"), "license.dat")

    private fun defaultBaseDir(): File {
        val home = System.getProperty("user.home")
        if (!home.isNullOrBlank() && home != "/" && File(home).canWrite()) {
            return File(home, ".daishu_tuner")
        }
        val tmp = System.getProperty("java.io.tmpdir") ?: "."
        return File(tmp, ".daishu_tuner")
    }

    private fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val RECEIPT_MAGIC_V1 = "DAISHU-LIC/v1"
        internal const val OFFLINE_TOKEN_MIN_LENGTH = 8
    }
}

/** 本地离线许可证收据（v1 占位结构）。 */
internal data class OfflineLicenseReceipt(
    val productId: String,
    val tokenHash: String,
    val issuedAtEpochMs: Long
) {
    /** v1 占位格式只校验结构完整性；真实签名校验在后续版本接入。 */
    fun isStructureValid(): Boolean {
        return productId.isNotBlank() &&
            tokenHash.length == 64 &&
            tokenHash.all { it in '0'..'9' || it in 'a'..'f' } &&
            issuedAtEpochMs > 0L
    }

    fun serialize(): String = buildString {
        appendLine("DAISHU-LIC/v1")
        appendLine("productId=$productId")
        appendLine("tokenHash=$tokenHash")
        appendLine("issuedAt=$issuedAtEpochMs")
    }
}

/**
 * 对外门面：解析买断报价、加载权益快照、保存离线许可证。
 *
 * @param gateway 默认 [OfflineFreeGateway]；接入 Play Billing 时注入渠道实现即可。
 */
class LifetimeBuyoutManager(
    private val gateway: BillingGateway = OfflineFreeGateway()
) {

    /** 按 Locale 解析一次性买断报价（未知币种回退 USD）。 */
    fun resolveOfferForLocale(locale: Locale): BuyoutCurrencyOffer = BuyoutOfferCatalog.resolve(locale)

    /** 从本地持久化状态加载权益快照。 */
    fun loadSnapshot(baseDir: File): EntitlementSnapshot {
        return when (val g = gateway) {
            is OfflineFreeGateway -> {
                val receipt = g.readReceipt(baseDir)
                if (receipt != null && receipt.isStructureValid()) {
                    EntitlementSnapshot(tier = PlanTier.PRO, activeProductId = receipt.productId)
                } else {
                    EntitlementSnapshot(tier = PlanTier.FREE)
                }
            }
            else -> gateway.loadSnapshot()
        }
    }

    companion object {
        fun forFilesDir(@Suppress("UNUSED_PARAMETER") filesDir: File): LifetimeBuyoutManager =
            LifetimeBuyoutManager(OfflineFreeGateway())
    }

    /**
     * 保存本地离线许可证（v1 占位签名校验 + 原子落盘），返回 PRO 快照。
     */
    fun saveOfflineLicense(baseDir: File, token: String, productId: String): EntitlementSnapshot {
        return when (val g = gateway) {
            is OfflineFreeGateway -> {
                require(token.isNotBlank()) { "license token must not be blank" }
                require(token.length >= OfflineFreeGateway.OFFLINE_TOKEN_MIN_LENGTH) {
                    "license token too short for v1 placeholder format"
                }
                val receipt = OfflineLicenseReceipt(
                    productId = productId.trim(),
                    tokenHash = sha256Hex(token),
                    issuedAtEpochMs = System.currentTimeMillis()
                )
                g.writeReceiptAtomic(baseDir, receipt)
                EntitlementSnapshot(tier = PlanTier.PRO, activeProductId = receipt.productId)
            }
            else -> gateway.verifyAndPersistLicense(baseDir, token, productId)
        }
    }

    private fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
