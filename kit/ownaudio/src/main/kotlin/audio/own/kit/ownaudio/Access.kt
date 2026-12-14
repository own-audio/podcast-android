package audio.own.kit.ownaudio

import kotlinx.serialization.Serializable
import okhttp3.RequestBody.Companion.toRequestBody

// Who in the household may hear what: each member's default for a kind of item and their
// exceptions, item by item. The server keeps these on `/api/v1` only, by design: they were left
// out of `/api/v2` (the server's docs/api-v1-v2-coverage.md). So these two calls are the kit's
// only `/api/v1` requests; the same access token works there.

/** The kinds the server keeps defaults and exceptions for. Music goes by songs, podcasts by shows. */
object MediaKind {
    const val MUSIC = "music"
    const val AUDIOBOOK = "audiobook"
    const val PODCAST = "podcast"
}

/** One member's rules (`GET /api/v1/family/members/{id}/access`). */
@Serializable
data class MemberAccess(
    val userId: String,
    /** A kind with no row here is `allow_all`. */
    val policies: List<Policy> = emptyList(),
    /** Exceptions to the kind's default, item by item. */
    val grants: List<Grant> = emptyList(),
) {
    @Serializable
    data class Policy(val mediaKind: String, val policy: String)

    @Serializable
    data class Grant(val mediaKind: String, val itemId: String, val effect: String)

    /** Whether items of [kind] are open to the member unless an exception says otherwise. */
    fun allowsByDefault(kind: String): Boolean = (policies.firstOrNull { it.mediaKind == kind }?.policy ?: "allow_all") == "allow_all"
}

/** What a member's rules say of a group of items: all open to them, some, or none. */
enum class GroupState { ALL, SOME, NONE }

/** A member's exceptions for one kind, as `PUT …/grants` takes them. */
data class GrantLists(val allow: List<String>, val deny: List<String>)

/** Each of [ids] by its own exception, else by the kind's default. */
fun MemberAccess.groupState(kind: String, ids: List<String>): GroupState {
    val allowsByDefault = allowsByDefault(kind)
    val exceptions = grants.filter { it.mediaKind == kind }.associate { it.itemId to it.effect }
    val allowed = ids.count { (exceptions[it] ?: if (allowsByDefault) "allow" else "deny") == "allow" }
    return when (allowed) {
        ids.size -> GroupState.ALL
        0 -> GroupState.NONE
        else -> GroupState.SOME
    }
}

/**
 * The member's whole list of exceptions for [kind] once [ids] are all allowed or all denied.
 * Their other exceptions stay. Only what differs from the member's default is stored: writing
 * the default itself would freeze today's default into every item, and a later change of it
 * would quietly do nothing.
 */
fun MemberAccess.withGroup(kind: String, ids: List<String>, allow: Boolean): GrantLists {
    val allowsByDefault = allowsByDefault(kind)
    val effects = LinkedHashMap<String, String>()
    grants.filter { it.mediaKind == kind }.forEach { effects[it.itemId] = it.effect }
    for (id in ids) {
        if (allow == allowsByDefault) effects.remove(id) else effects[id] = if (allow) "allow" else "deny"
    }
    return GrantLists(
        allow = effects.filterValues { it == "allow" }.keys.toList(),
        deny = effects.filterValues { it != "allow" }.keys.toList(),
    )
}

@Serializable
internal data class GrantsBody(val mediaKind: String, val allow: List<String>, val deny: List<String>)

/** A member's default and exceptions. Family admins only. */
suspend fun OwnAudioClient.memberAccess(userId: String): MemberAccess =
    decode("access", MemberAccess.serializer(), v1("GET", "family/members/$userId/access", null))

/**
 * Replaces **all** of a member's exceptions for [kind]: whatever is not in [allow] or [deny]
 * stops being one. Read [memberAccess] just before, and change only what is meant to change.
 * Family admins only.
 */
suspend fun OwnAudioClient.replaceMemberGrants(userId: String, kind: String, allow: List<String>, deny: List<String>) {
    v1("PUT", "family/members/$userId/grants", CanonicalJson.encode(GrantsBody.serializer(), GrantsBody(kind, allow, deny)))
}

// Never answered from the answer cache: these are read just before a full replace.
private suspend fun OwnAudioClient.v1(method: String, path: String, jsonBody: String?): ByteArray {
    if (isOffline()) throw OwnAudioException.Offline
    return authorized { token ->
        base(rootUrl("api/v1/$path"))
            .method(method, jsonBody?.toRequestBody(OwnAudioClient.JSON_TYPE))
            .header("Authorization", "Bearer $token")
            .build()
    }
}

/**
 * Who may hear a group of items (an album's or an artist's songs, a book, a show), as a family
 * admin chooses it: the members whose access can be restricted and what their rules say now.
 * Admins, people not active and invitations not yet taken are left out: the server never
 * restricts the first, and the others can't listen.
 *
 * [privateIds] are the admin's own items not shared yet; [save] shares them first, so "only for
 * Jana" never passes through "everyone".
 */
data class GroupAudience(
    val kind: String,
    val sharedIds: List<String>,
    val privateIds: List<String>,
    val choices: List<Choice>,
) {
    data class Choice(val member: Member, val state: GroupState)

    val allIds: List<String> get() = sharedIds + privateIds

    /** The members ticked when the sheet opens: those who can hear all of it already. */
    val initiallyAllowed: Set<String> get() = choices.filter { it.state == GroupState.ALL }.map { it.member.userId }.toSet()
}

/** The members to choose from and their state for this group; ids as the API knows them. */
suspend fun OwnAudioClient.groupAudience(kind: String, sharedIds: List<String>, privateIds: List<String>): GroupAudience {
    val members = members().filter { it.role != "admin" && it.active && !it.pending }
    val choices = members.map { member ->
        val access = memberAccess(member.userId)
        val state = if (sharedIds.isEmpty()) GroupState.NONE else access.groupState(kind, sharedIds)
        // Something still private: nobody hears all of it yet.
        GroupAudience.Choice(member, if (state == GroupState.ALL && privateIds.isNotEmpty()) GroupState.SOME else state)
    }
    return GroupAudience(kind, sharedIds, privateIds, choices)
}

/**
 * Shares [GroupAudience.privateIds] with [share] (what the app already uses to change
 * visibility), then writes each changed member's exceptions: [allowed] may hear the whole group,
 * the rest none of it. A member whose answer is unchanged is skipped, unless something was newly
 * shared. Each member's rules are read again just before their write, since it replaces all of
 * them and a stale copy would undo an exception made a moment ago.
 */
suspend fun OwnAudioClient.saveGroupAudience(audience: GroupAudience, allowed: Set<String>, share: suspend (List<String>) -> Unit) {
    if (audience.privateIds.isNotEmpty()) share(audience.privateIds)
    for (choice in audience.choices) {
        val want = choice.member.userId in allowed
        if (audience.privateIds.isEmpty() && choice.state == (if (want) GroupState.ALL else GroupState.NONE)) continue
        val fresh = memberAccess(choice.member.userId)
        val next = fresh.withGroup(audience.kind, audience.allIds, want)
        replaceMemberGrants(choice.member.userId, audience.kind, next.allow, next.deny)
    }
}
