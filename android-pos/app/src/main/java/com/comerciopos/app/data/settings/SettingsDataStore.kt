package com.comerciopos.app.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.comerciopos.app.authentication.ContextPreferencesStore
import com.comerciopos.app.domain.model.BusinessVertical
import com.comerciopos.app.domain.model.PaperWidth
import com.comerciopos.app.domain.model.StoreSettings
import com.comerciopos.app.domain.model.ThemeMode
import com.comerciopos.app.sync.SyncSettingsProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.posDataStore: DataStore<Preferences> by preferencesDataStore(name = "comercio_pos_settings")

@Singleton
class SettingsDataStore @Inject constructor(
    @ApplicationContext private val context: Context
) : ContextPreferencesStore, SyncSettingsProvider {

    private object Keys {
        val BUSINESS_NAME = stringPreferencesKey("business_name")
        val VERTICAL = stringPreferencesKey("business_vertical")
        val VERTICAL_CONFIGURED = booleanPreferencesKey("vertical_configured")
        val ACTIVE_COMPANY_ID = longPreferencesKey("active_company_id")
        val ACTIVE_BRANCH_ID = longPreferencesKey("active_branch_id")
        val ACTIVE_TERMINAL_ID = longPreferencesKey("active_terminal_id")
        val SYNC_SERVER_URL = stringPreferencesKey("sync_server_url")
        val AUTO_SYNC_ENABLED = booleanPreferencesKey("auto_sync_enabled")
        val LOGO_URI = stringPreferencesKey("logo_uri")
        val ADDRESS = stringPreferencesKey("address")
        val PHONE = stringPreferencesKey("phone")
        val CURRENCY_CODE = stringPreferencesKey("currency_code")
        val CURRENCY_SYMBOL = stringPreferencesKey("currency_symbol")
        val DATE_FORMAT = stringPreferencesKey("date_format")
        val TAX_RATE = doublePreferencesKey("tax_rate")
        val TAX_INCLUDED = booleanPreferencesKey("tax_included")
        val PAPER_WIDTH = stringPreferencesKey("paper_width")
        val PRINTER_MAC = stringPreferencesKey("printer_mac")
        val PRINTER_NAME = stringPreferencesKey("printer_name")
        val PRINTER_DENSITY = intPreferencesKey("printer_density")
        val PRINTER_FONT_SCALE = intPreferencesKey("printer_font_scale")
        val TICKET_HEADER = stringPreferencesKey("ticket_header")
        val TICKET_FOOTER = stringPreferencesKey("ticket_footer")
        val CUSTOM_PAYMENT_LABEL = stringPreferencesKey("custom_payment_label")
        val ENABLE_SOUNDS = booleanPreferencesKey("enable_sounds")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val UI_FONT_SCALE = floatPreferencesKey("ui_font_scale")
        val LOW_STOCK_DEFAULT = doublePreferencesKey("low_stock_default")
        val BACKUP_REMINDER_DAYS = intPreferencesKey("backup_reminder_days")
        val ENCRYPT_BACKUPS = booleanPreferencesKey("encrypt_backups")
        val CUSTOM_EXTRA_FIELD_LABEL = stringPreferencesKey("custom_extra_field_label")
    }

    val settingsFlow: Flow<StoreSettings> = context.posDataStore.data.map { prefs ->
        val vertical = prefs[Keys.VERTICAL]?.let { v ->
            BusinessVertical.entries.firstOrNull { it.name == v }
        } ?: BusinessVertical.COMERCIO_GENERAL

        StoreSettings(
            businessName = prefs[Keys.BUSINESS_NAME] ?: "Mi Comercio",
            vertical = vertical,
            verticalConfigured = prefs[Keys.VERTICAL_CONFIGURED] ?: false,
            activeCompanyId = prefs[Keys.ACTIVE_COMPANY_ID] ?: 1L,
            activeBranchId = prefs[Keys.ACTIVE_BRANCH_ID] ?: 1L,
            activePosTerminalId = prefs[Keys.ACTIVE_TERMINAL_ID] ?: 1L,
            syncServerUrl = prefs[Keys.SYNC_SERVER_URL] ?: "",
            autoSyncEnabled = prefs[Keys.AUTO_SYNC_ENABLED] ?: true,
            logoUri = prefs[Keys.LOGO_URI]?.takeIf { it.isNotBlank() },
            address = prefs[Keys.ADDRESS] ?: "Dirección del establecimiento",
            phone = prefs[Keys.PHONE] ?: "",
            currencyCode = prefs[Keys.CURRENCY_CODE] ?: "MXN",
            currencySymbol = prefs[Keys.CURRENCY_SYMBOL] ?: "$",
            dateFormatPattern = prefs[Keys.DATE_FORMAT] ?: "dd/MM/yyyy HH:mm",
            taxRatePercent = prefs[Keys.TAX_RATE] ?: 16.0,
            taxIncludedInPrice = prefs[Keys.TAX_INCLUDED] ?: true,
            paperWidth = prefs[Keys.PAPER_WIDTH]?.let { name ->
                PaperWidth.entries.firstOrNull { it.name == name }
            } ?: PaperWidth.MM_58,
            printerMacAddress = prefs[Keys.PRINTER_MAC]?.takeIf { it.isNotBlank() },
            printerName = prefs[Keys.PRINTER_NAME]?.takeIf { it.isNotBlank() },
            printerDensity = prefs[Keys.PRINTER_DENSITY] ?: 2,
            printerFontScale = prefs[Keys.PRINTER_FONT_SCALE] ?: 1,
            ticketHeader = prefs[Keys.TICKET_HEADER] ?: "¡Gracias por su preferencia!",
            ticketFooter = prefs[Keys.TICKET_FOOTER] ?: "Conserve su ticket para aclaraciones.",
            customPaymentMethodLabel = prefs[Keys.CUSTOM_PAYMENT_LABEL] ?: "Vales / Crédito",
            enableSounds = prefs[Keys.ENABLE_SOUNDS] ?: true,
            themeMode = prefs[Keys.THEME_MODE]?.let { name ->
                ThemeMode.entries.firstOrNull { it.name == name }
            } ?: ThemeMode.SYSTEM,
            uiFontScale = prefs[Keys.UI_FONT_SCALE] ?: 1.0f,
            lowStockAlertThresholdDefault = prefs[Keys.LOW_STOCK_DEFAULT] ?: 5.0,
            autoBackupReminderDays = prefs[Keys.BACKUP_REMINDER_DAYS] ?: 7,
            encryptBackupsByDefault = prefs[Keys.ENCRYPT_BACKUPS] ?: false,
            customVerticalExtraFieldLabel = prefs[Keys.CUSTOM_EXTRA_FIELD_LABEL] ?: vertical.defaultExtraFieldLabel
        )
    }

    suspend fun getCurrent(): StoreSettings = settingsFlow.first()

    suspend fun updateSettings(transform: (StoreSettings) -> StoreSettings) {
        val current = getCurrent()
        val updated = transform(current)
        context.posDataStore.edit { prefs ->
            prefs[Keys.BUSINESS_NAME] = updated.businessName
            prefs[Keys.VERTICAL] = updated.vertical.name
            prefs[Keys.VERTICAL_CONFIGURED] = updated.verticalConfigured
            prefs[Keys.ACTIVE_COMPANY_ID] = updated.activeCompanyId
            prefs[Keys.ACTIVE_BRANCH_ID] = updated.activeBranchId
            prefs[Keys.ACTIVE_TERMINAL_ID] = updated.activePosTerminalId
            prefs[Keys.SYNC_SERVER_URL] = updated.syncServerUrl.trim()
            prefs[Keys.AUTO_SYNC_ENABLED] = updated.autoSyncEnabled
            prefs[Keys.LOGO_URI] = updated.logoUri.orEmpty()
            prefs[Keys.ADDRESS] = updated.address
            prefs[Keys.PHONE] = updated.phone
            prefs[Keys.CURRENCY_CODE] = updated.currencyCode
            prefs[Keys.CURRENCY_SYMBOL] = updated.currencySymbol
            prefs[Keys.DATE_FORMAT] = updated.dateFormatPattern
            prefs[Keys.TAX_RATE] = updated.taxRatePercent.coerceIn(0.0, 50.0)
            prefs[Keys.TAX_INCLUDED] = updated.taxIncludedInPrice
            prefs[Keys.PAPER_WIDTH] = updated.paperWidth.name
            prefs[Keys.PRINTER_MAC] = updated.printerMacAddress.orEmpty()
            prefs[Keys.PRINTER_NAME] = updated.printerName.orEmpty()
            prefs[Keys.PRINTER_DENSITY] = updated.printerDensity.coerceIn(0, 4)
            prefs[Keys.PRINTER_FONT_SCALE] = updated.printerFontScale.coerceIn(1, 2)
            prefs[Keys.TICKET_HEADER] = updated.ticketHeader
            prefs[Keys.TICKET_FOOTER] = updated.ticketFooter
            prefs[Keys.CUSTOM_PAYMENT_LABEL] = updated.customPaymentMethodLabel
            prefs[Keys.ENABLE_SOUNDS] = updated.enableSounds
            prefs[Keys.THEME_MODE] = updated.themeMode.name
            prefs[Keys.UI_FONT_SCALE] = updated.uiFontScale.coerceIn(0.85f, 1.3f)
            prefs[Keys.LOW_STOCK_DEFAULT] = updated.lowStockAlertThresholdDefault.coerceAtLeast(0.0)
            prefs[Keys.BACKUP_REMINDER_DAYS] = updated.autoBackupReminderDays.coerceIn(1, 90)
            prefs[Keys.ENCRYPT_BACKUPS] = updated.encryptBackupsByDefault
            prefs[Keys.CUSTOM_EXTRA_FIELD_LABEL] = updated.customVerticalExtraFieldLabel
        }
    }

    suspend fun saveSelectedPrinter(name: String, macAddress: String) {
        updateSettings { it.copy(printerName = name, printerMacAddress = macAddress) }
    }

    override suspend fun getSavedContextIds(): Triple<Long, Long, Long> {
        val current = getCurrent()
        return Triple(current.activeCompanyId, current.activeBranchId, current.activePosTerminalId)
    }

    override suspend fun saveActiveContext(companyId: Long, branchId: Long, terminalId: Long) {
        updateSettings {
            it.copy(
                activeCompanyId = companyId,
                activeBranchId = branchId,
                activePosTerminalId = terminalId
            )
        }
    }

    override suspend fun getSyncServerUrl(): String = getCurrent().syncServerUrl

    override suspend fun isAutoSyncEnabled(): Boolean = getCurrent().autoSyncEnabled
}
