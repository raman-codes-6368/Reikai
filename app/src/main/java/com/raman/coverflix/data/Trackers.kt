package com.raman.coverflix.data

import com.raman.coverflix.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.security.SecureRandom
import java.time.OffsetDateTime
import kotlin.math.roundToInt

/**
 * OAuth client ids are the developer's, injected at build time (see app/build.gradle.kts and the README):
 *   ANILIST_CLIENT_ID / MAL_CLIENT_ID  →  BuildConfig. They are public identifiers, not secrets, and no client
 *   secret is ever shipped: AniList uses the implicit grant and MyAnimeList uses the code grant with PKCE.
 * Users are never asked for an id. When a build has none, sign-in is reported as unavailable instead of failing.
 */
const val ANILIST_REDIRECT = "coverflix://anilist"
const val MAL_REDIRECT = "coverflix://mal"

object TrackerConfig {
    fun clientId(service: String): String =
        (if (service == "anilist") BuildConfig.ANILIST_CLIENT_ID else BuildConfig.MAL_CLIENT_ID).trim()

    fun isConfigured(service: String) = clientId(service).isNotBlank()

    fun label(service: String) = if (service == "anilist") "AniList" else "MyAnimeList"
}

/** The provider rejected the token (expired, revoked, or the app's access was removed): the user must reconnect. */
class AuthExpiredException(val service: String) : Exception("session expired")

/** Too many requests; try again after [retryAfterSec] (0 = unknown). */
class RateLimitedException(val retryAfterSec: Int) : Exception("rate limited")

/** The service answered but refused this request. [code] is the HTTP status (4xx = retrying won't help). */
class ApiException(val code: Int, message: String) : Exception(message)

private fun apiMessage(body: String, fallback: String): String = runCatching {
    val j = JSONObject(body)
    j.optJSONArray("errors")?.optJSONObject(0)?.optString("message")?.takeIf { it.isNotBlank() }
        ?: j.optString("message").takeIf { it.isNotBlank() }
        ?: j.optString("error_description").takeIf { it.isNotBlank() }
        ?: j.optString("error").takeIf { it.isNotBlank() }
}.getOrNull() ?: fallback

private fun looksLikeBadToken(body: String) =
    body.contains("invalid token", true) || body.contains("invalid_token", true) || body.contains("expired", true) && body.contains("token", true)

/** AniList account: sign-in (implicit grant), list pull, list updates, favourites. */
object AniListApi {
    private const val URL = "https://graphql.anilist.co"
    private const val YEAR_S = 364L * 24 * 3600

    /** AniList only offers the implicit grant to apps without a server (the authorization-code grant needs a client secret). */
    fun authUrl(clientId: String) =
        "https://anilist.co/api/v2/oauth/authorize?client_id=${Http.enc(clientId.trim())}&response_type=token"

    private suspend fun gql(token: String?, query: String, vars: JSONObject): JSONObject {
        val body = JSONObject().put("query", query).put("variables", vars).toString()
        val headers = if (token != null) mapOf("Authorization" to "Bearer $token") else emptyMap()
        val text = try {
            Http.postJson(URL, body, 20_000, headers)
        } catch (e: HttpException) {
            throw when {
                e.code == 401 || (e.code == 400 && looksLikeBadToken(e.body)) -> AuthExpiredException("anilist")
                e.code == 429 -> RateLimitedException(e.retryAfterSec)
                else -> ApiException(e.code, apiMessage(e.body, "AniList error ${e.code}"))
            }
        }
        val j = JSONObject(text)
        val errs = j.optJSONArray("errors")
        if (errs != null && errs.length() > 0 && j.isNull("data")) {
            val first = errs.getJSONObject(0)
            val msg = first.optString("message")
            if (msg.contains("invalid token", true)) throw AuthExpiredException("anilist")
            throw ApiException(first.optInt("status", 400), msg.ifBlank { "AniList error" })
        }
        return j
    }

    suspend fun account(token: String, expiresInSec: Long = 0): TrackerAccount {
        val v = gql(token, "query{ Viewer{ id name avatar{large} } }", JSONObject())
            .optJSONObject("data")?.optJSONObject("Viewer") ?: throw ApiException(502, "Couldn’t read your AniList profile")
        val ttl = if (expiresInSec > 0) expiresInSec else YEAR_S
        return TrackerAccount(
            "anilist", token, "", System.currentTimeMillis() + ttl * 1000L,
            v.getInt("id").toString(), v.getString("name"), v.optJSONObject("avatar")?.str("large")
        )
    }

    /** The user's whole anime list (all statuses, incl. rewatching), fetched in chunks of 500. */
    suspend fun library(userId: String, token: String): List<TrackEntry> {
        val out = LinkedHashMap<String, TrackEntry>()
        var chunk = 1
        while (chunk <= 20) {
            val q = "query(\$u:Int,\$c:Int){ MediaListCollection(userId:\$u,type:ANIME,chunk:\$c,perChunk:500){ " +
                "hasNextChunk lists{ entries{ status progress score(format:POINT_10_DECIMAL) updatedAt media{ ${AniList.LITE} } } } } }"
            val vars = JSONObject().put("u", userId.toInt()).put("c", chunk)
            val col = gql(token, q, vars).optJSONObject("data")?.optJSONObject("MediaListCollection") ?: break
            withContext(Dispatchers.Default) {
                val lists = col.optJSONArray("lists")
                if (lists != null) for (i in 0 until lists.length()) {
                    val entries = lists.getJSONObject(i).optJSONArray("entries") ?: continue
                    for (j in 0 until entries.length()) {
                        val e = entries.getJSONObject(j)
                        val title = e.optJSONObject("media")?.let { AniList.parse(it) } ?: continue
                        out.putIfAbsent(
                            title.id,
                            TrackEntry(
                                title, ListStatus.fromAni(e.optString("status")), e.optInt("progress"),
                                e.optDouble("score", 0.0), e.optLong("updatedAt") * 1000L, fromAni = true
                            )
                        )
                    }
                }
            }
            if (!col.optBoolean("hasNextChunk")) break
            chunk++
        }
        return out.values.toList()
    }

    /** AniList ids of the user's favourite anime. */
    suspend fun favourites(token: String): Set<String> {
        val out = HashSet<String>()
        var page = 1
        while (page <= 40) {
            val q = "query(\$p:Int){ Viewer{ favourites{ anime(page:\$p,perPage:25){ pageInfo{ hasNextPage } nodes{ id } } } } }"
            val conn = gql(token, q, JSONObject().put("p", page)).optJSONObject("data")?.optJSONObject("Viewer")
                ?.optJSONObject("favourites")?.optJSONObject("anime") ?: break
            conn.optJSONArray("nodes")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.optInt("id")?.takeIf { it > 0 }?.let { out.add(it.toString()) } }
            if (conn.optJSONObject("pageInfo")?.optBoolean("hasNextPage") != true) break
            page++
        }
        return out
    }

    /** Sets favourite on or off (AniList only has a toggle, so the current state is read first). */
    suspend fun setFavourite(token: String, mediaId: String, want: Boolean) {
        val now = gql(token, "query(\$m:Int){ Media(id:\$m,type:ANIME){ isFavourite } }", JSONObject().put("m", mediaId.toInt()))
            .optJSONObject("data")?.optJSONObject("Media")?.optBoolean("isFavourite") ?: throw ApiException(404, "Not found on AniList")
        if (now == want) return
        gql(token, "mutation(\$m:Int){ ToggleFavourite(animeId:\$m){ anime{ pageInfo{ total } } } }", JSONObject().put("m", mediaId.toInt()))
    }

    suspend fun save(token: String, mediaId: String, status: ListStatus, progress: Int, score: Double) {
        val q = "mutation(\$m:Int,\$s:MediaListStatus,\$p:Int,\$r:Int){ " +
            "SaveMediaListEntry(mediaId:\$m,status:\$s,progress:\$p,scoreRaw:\$r){ id } }"
        val vars = JSONObject().put("m", mediaId.toInt()).put("s", status.ani).put("p", progress)
            .put("r", (score * 10).roundToInt().coerceIn(0, 100))
        gql(token, q, vars).optJSONObject("data")?.optJSONObject("SaveMediaListEntry") ?: throw ApiException(502, "AniList didn’t accept the update")
    }

    suspend fun remove(token: String, mediaId: String) {
        val look = gql(token, "query(\$m:Int){ Media(id:\$m,type:ANIME){ mediaListEntry{ id } } }", JSONObject().put("m", mediaId.toInt()))
        val entry = look.optJSONObject("data")?.optJSONObject("Media")?.optJSONObject("mediaListEntry")?.optInt("id") ?: return
        if (entry <= 0) return
        gql(token, "mutation(\$i:Int){ DeleteMediaListEntry(id:\$i){ deleted } }", JSONObject().put("i", entry))
    }

    /** AniList id for a MyAnimeList id (public lookup). Network failures propagate so callers can retry later. */
    suspend fun aniIdForMal(mal: String): String? = lookup {
        gql(null, "query(\$m:Int){ Media(idMal:\$m,type:ANIME){ id } }", JSONObject().put("m", mal.toInt()))
            .optJSONObject("data")?.optJSONObject("Media")?.optInt("id")?.takeIf { it > 0 }?.toString()
    }

    suspend fun malIdForAni(ani: String): String? = lookup {
        gql(null, "query(\$i:Int){ Media(id:\$i,type:ANIME){ idMal } }", JSONObject().put("i", ani.toInt()))
            .optJSONObject("data")?.optJSONObject("Media")?.optInt("idMal")?.takeIf { it > 0 }?.toString()
    }

    /** null = "no such mapping" (404 etc.); IO problems and rate limits still throw. */
    private suspend fun <T> lookup(block: suspend () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        throw e
    } catch (e: RateLimitedException) {
        throw e
    } catch (e: Exception) {
        null
    }
}

/** MyAnimeList account: OAuth2 code grant + PKCE (MAL only supports the "plain" method), list pull, list updates. */
object MalApi {
    private const val API = "https://api.myanimelist.net/v2"
    private const val TOKEN = "https://myanimelist.net/v1/oauth2/token"
    private const val CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"

    fun randomString(n: Int): String {
        val r = SecureRandom()
        return buildString { repeat(n) { append(CHARS[r.nextInt(CHARS.length)]) } }
    }

    /** With method "plain" the challenge is the verifier itself (43–128 unreserved characters). */
    fun authUrl(clientId: String, verifier: String, state: String) =
        "https://myanimelist.net/v1/oauth2/authorize?response_type=code&client_id=${Http.enc(clientId.trim())}" +
            "&code_challenge=$verifier&code_challenge_method=plain&state=$state&redirect_uri=${Http.enc(MAL_REDIRECT)}"

    private fun auth(token: String) = mapOf("Authorization" to "Bearer $token")

    /** Runs a MAL request, translating failures into the typed errors the sync engine understands. */
    private suspend fun <T> mal(block: suspend () -> T): T = try {
        block()
    } catch (e: HttpException) {
        throw when {
            e.code == 401 -> AuthExpiredException("mal")
            e.code == 429 -> RateLimitedException(e.retryAfterSec)
            else -> ApiException(e.code, apiMessage(e.body, "MyAnimeList error ${e.code}"))
        }
    }

    /** (user id, name, picture) */
    suspend fun profile(token: String): Triple<String, String, String?> = mal {
        val me = JSONObject(Http.get("$API/users/@me", 20_000, auth(token)))
        Triple(me.optInt("id").toString(), me.optString("name", "MyAnimeList user"), me.str("picture"))
    }

    private suspend fun accountFrom(tok: JSONObject): TrackerAccount {
        val access = tok.getString("access_token")
        val (id, name, pic) = profile(access)
        return TrackerAccount(
            "mal", access, tok.optString("refresh_token"),
            System.currentTimeMillis() + tok.optLong("expires_in", 2_400_000L) * 1000L, id, name, pic
        )
    }

    suspend fun exchange(clientId: String, code: String, verifier: String): TrackerAccount {
        val tok = JSONObject(
            mal {
                Http.sendForm(
                    "POST", TOKEN, mapOf(
                        "client_id" to clientId.trim(), "grant_type" to "authorization_code", "code" to code,
                        "redirect_uri" to MAL_REDIRECT, "code_verifier" to verifier
                    )
                )
            }
        )
        return accountFrom(tok)
    }

    /** A rejected refresh token (400 invalid_grant / 401) means the user revoked access: [AuthExpiredException]. */
    suspend fun refresh(clientId: String, a: TrackerAccount): TrackerAccount {
        val text = try {
            Http.sendForm(
                "POST", TOKEN, mapOf("client_id" to clientId.trim(), "grant_type" to "refresh_token", "refresh_token" to a.refresh)
            )
        } catch (e: HttpException) {
            throw when (e.code) {
                400, 401, 403 -> AuthExpiredException("mal")
                429 -> RateLimitedException(e.retryAfterSec)
                else -> ApiException(e.code, apiMessage(e.body, "MyAnimeList error ${e.code}"))
            }
        }
        val tok = JSONObject(text)
        return a.copy(
            token = tok.getString("access_token"),
            refresh = tok.optString("refresh_token").ifBlank { a.refresh },
            expires = System.currentTimeMillis() + tok.optLong("expires_in", 2_400_000L) * 1000L,
            expired = false
        )
    }

    suspend fun library(token: String): List<TrackEntry> {
        val out = ArrayList<TrackEntry>()
        var url: String? = "$API/users/@me/animelist?fields=list_status,num_episodes,mean,media_type,status,start_date," +
            "synopsis,alternative_titles&limit=1000&nsfw=false"
        var pages = 0
        while (url != null && pages < 20) {
            val page: String = url
            val j = JSONObject(mal { Http.get(page, 30_000, auth(token)) })
            withContext(Dispatchers.Default) {
                val arr = j.optJSONArray("data")
                if (arr != null) for (i in 0 until arr.length()) parse(arr.getJSONObject(i))?.let { out.add(it) }
            }
            url = j.optJSONObject("paging")?.str("next")
            pages++
        }
        return out
    }

    private fun parse(o: JSONObject): TrackEntry? {
        val n = o.optJSONObject("node") ?: return null
        val ls = o.optJSONObject("list_status") ?: return null
        val id = n.optInt("id").takeIf { it > 0 }?.toString() ?: return null
        val name = n.optJSONObject("alternative_titles")?.str("en") ?: n.str("title") ?: return null
        val pic = n.optJSONObject("main_picture")?.let { it.str("large") ?: it.str("medium") }
        val eps = n.optInt("num_episodes")
        val start = n.str("start_date")
        val type = n.str("media_type")?.let { if (it.length <= 3) it.uppercase() else it.replace('_', ' ').replaceFirstChar { c -> c.uppercase() } }
        val title = Title(
            id = id, kind = Kind.ANIME, name = name, overview = n.str("synopsis") ?: "",
            poster = pic, backdrop = pic, year = start?.take(4) ?: "", rating = n.optDouble("mean", 0.0),
            extra = listOfNotNull(type, eps.takeIf { it > 0 }?.let { "$it eps" }).joinToString(" • "),
            status = statusLabel(n.str("status")?.replace('_', ' ')),
            released = start?.takeIf { it.length >= 10 }?.take(10) ?: "",
            malId = id, episodes = eps
        )
        val updated = runCatching { OffsetDateTime.parse(ls.optString("updated_at")).toInstant().toEpochMilli() }.getOrDefault(0L)
        return TrackEntry(
            title, ListStatus.fromMal(ls.optString("status"), ls.optBoolean("is_rewatching")), ls.optInt("num_episodes_watched"),
            ls.optDouble("score", 0.0), updated, fromMal = true
        )
    }

    suspend fun save(token: String, malId: String, status: ListStatus, progress: Int, score: Double) {
        mal {
            Http.sendForm(
                "PUT", "$API/anime/$malId/my_list_status",
                mapOf(
                    "status" to status.mal, "num_watched_episodes" to progress.toString(),
                    "score" to score.roundToInt().coerceIn(0, 10).toString(),
                    // always sent, so leaving "Rewatching" clears the flag on MAL
                    "is_rewatching" to (status == ListStatus.REWATCHING).toString()
                ),
                auth(token)
            )
        }
    }

    suspend fun remove(token: String, malId: String) {
        // 404 just means it wasn't on the list.
        try {
            mal { Http.delete("$API/anime/$malId/my_list_status", auth(token)) }
        } catch (e: ApiException) {
            if (e.code != 404) throw e
        }
    }
}
