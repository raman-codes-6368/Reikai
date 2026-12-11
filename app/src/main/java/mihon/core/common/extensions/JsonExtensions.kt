package mihon.core.common.extensions

import kotlinx.serialization.json.JsonObject

private val EmptyJsonObject = JsonObject(emptyMap())

/** An empty [JsonObject] shared by every model that carries optional extension data. */
val JsonObject.Companion.EMPTY: JsonObject
    get() = EmptyJsonObject
