package it.bart.echowrist

import io.rebble.pebblekit2.client.BasePebbleListenerService
import io.rebble.pebblekit2.common.model.PebbleDictionaryItem
import io.rebble.pebblekit2.common.model.ReceiveResult
import io.rebble.pebblekit2.common.model.WatchIdentifier
import java.util.UUID

/**
 * Riceve i messaggi dell'orologio direttamente dall'app Pebble (PebbleKit Android 2).
 * Serve "companionApp" nel .pbw (tools/add-companion.ps1).
 */
class PebbleListenerService : BasePebbleListenerService() {

    override suspend fun onMessageReceived(
        watchappUUID: UUID,
        data: Map<UInt, PebbleDictionaryItem>,
        watch: WatchIdentifier
    ): ReceiveResult {
        if (watchappUUID != Watch.APP_UUID) return ReceiveResult.Ack
        val cmd = data[Watch.KEY_CMD]?.value as? String ?: return ReceiveResult.Ack
        val text = (data[Watch.KEY_TEXT]?.value as? String)?.take(400)
        val sel = (data[Watch.KEY_SEL]?.value as? Number)?.toInt()
        Bridge.onWatch(applicationContext, cmd, text, sel)
        return ReceiveResult.Ack
    }
}
