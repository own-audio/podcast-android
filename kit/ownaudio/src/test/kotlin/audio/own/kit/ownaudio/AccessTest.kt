package audio.own.kit.ownaudio

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessTest {

    private fun access(policy: String?, vararg grants: Pair<String, String>) = MemberAccess(
        userId = "u",
        policies = listOfNotNull(policy?.let { MemberAccess.Policy("music", it) }),
        grants = grants.map { (id, effect) -> MemberAccess.Grant("music", id, effect) } + MemberAccess.Grant("podcast", "p", "deny"),
    )

    @Test
    fun `a group follows the default when there are no exceptions, allow_all when there is no row`() {
        assertEquals(GroupState.ALL, access("allow_all").groupState("music", listOf("a", "b")))
        assertEquals(GroupState.ALL, access(null).groupState("music", listOf("a", "b")))
        assertEquals(GroupState.NONE, access("deny_all").groupState("music", listOf("a", "b")))
    }

    @Test
    fun `a group is some when exceptions split it`() {
        assertEquals(GroupState.SOME, access("deny_all", "a" to "allow").groupState("music", listOf("a", "b")))
        assertEquals(GroupState.SOME, access("allow_all", "b" to "deny").groupState("music", listOf("a", "b")))
    }

    @Test
    fun `allowing under deny_all adds exceptions and keeps the others`() {
        assertEquals(GrantLists(listOf("x", "a", "b"), emptyList()), access("deny_all", "x" to "allow").withGroup("music", listOf("a", "b"), true))
    }

    @Test
    fun `allowing under allow_all drops denials instead of storing the default`() {
        assertEquals(GrantLists(emptyList(), listOf("x")), access("allow_all", "a" to "deny", "x" to "deny").withGroup("music", listOf("a", "b"), true))
    }

    @Test
    fun `denying under allow_all stores denials, and another kind's exceptions are not sent`() {
        assertEquals(GrantLists(emptyList(), listOf("a")), access(null).withGroup("music", listOf("a"), false))
    }

    @Test
    fun `the audience leaves out admins, people not active and invitations, and reads v1`() = runBlocking {
        StubServer {
            when (it.url.encodedPath) {
                "/api/v2/family/members" -> json(
                    """[{"user_id":"jana","display_name":"Jana","role":"member"},
                        {"user_id":"boss","display_name":"Boss","role":"admin"},
                        {"user_id":"gone","display_name":"Gone","role":"member","active":false},
                        {"user_id":"new","display_name":"New","role":"member","pending":true},
                        {"user_id":"petr","display_name":"Petr","role":"member"}]""",
                )
                "/api/v1/family/members/jana/access" -> json("""{"user_id":"jana","policies":[],"grants":[]}""")
                else -> json("""{"user_id":"petr","policies":[{"media_kind":"music","policy":"deny_all"}],"grants":[{"media_kind":"music","item_id":"t1","effect":"allow"}]}""")
            }
        }.use { stub ->
            val audience = stub.client().groupAudience("music", sharedIds = listOf("t1", "t2"), privateIds = emptyList())
            assertEquals(listOf("jana" to GroupState.ALL, "petr" to GroupState.SOME), audience.choices.map { it.member.userId to it.state })
            assertEquals(setOf("jana"), audience.initiallyAllowed)
            assertEquals("Bearer a", stub.requests[1].headers["Authorization"])
        }
    }

    @Test
    fun `nobody hears all of a group that is still partly private`() = runBlocking {
        StubServer {
            when (it.url.encodedPath) {
                "/api/v2/family/members" -> json("""[{"user_id":"jana","display_name":"Jana","role":"member"}]""")
                else -> json("""{"user_id":"jana","policies":[],"grants":[]}""")
            }
        }.use { stub ->
            val audience = stub.client().groupAudience("music", sharedIds = listOf("t1"), privateIds = listOf("t2"))
            assertEquals(GroupState.SOME, audience.choices.single().state)
            val none = stub.client().groupAudience("music", sharedIds = emptyList(), privateIds = listOf("t2"))
            assertEquals(GroupState.NONE, none.choices.single().state)
        }
    }

    @Test
    fun `saving shares the private items first, then replaces each member's exceptions read fresh`() = runBlocking {
        StubServer {
            when {
                it.method == "PUT" -> noContent()
                it.url.encodedPath.endsWith("/jana/access") -> json("""{"user_id":"jana","policies":[],"grants":[{"media_kind":"music","item_id":"x","effect":"deny"}]}""")
                else -> json("""{"user_id":"petr","policies":[],"grants":[]}""")
            }
        }.use { stub ->
            val audience = GroupAudience(
                "music", sharedIds = listOf("t1"), privateIds = listOf("t2"),
                choices = listOf(
                    GroupAudience.Choice(Member("jana", "Jana"), GroupState.SOME),
                    GroupAudience.Choice(Member("petr", "Petr"), GroupState.SOME),
                ),
            )
            val shared = mutableListOf<String>()
            stub.client().saveGroupAudience(audience, allowed = setOf("petr")) { ids ->
                assertTrue(stub.requests.isEmpty())
                shared += ids
            }
            assertEquals(listOf("t2"), shared)
            assertEquals(
                listOf(
                    "GET /api/v1/family/members/jana/access", "PUT /api/v1/family/members/jana/grants",
                    "GET /api/v1/family/members/petr/access", "PUT /api/v1/family/members/petr/grants",
                ),
                stub.paths(),
            )
            assertEquals("""{"allow":[],"deny":["x","t1","t2"],"media_kind":"music"}""", stub.requests[1].text())
            assertEquals("""{"allow":[],"deny":[],"media_kind":"music"}""", stub.requests[3].text())
        }
    }

    @Test
    fun `a member whose answer did not change is not written`() = runBlocking {
        StubServer { json("""{"user_id":"jana","policies":[],"grants":[]}""") }.use { stub ->
            val audience = GroupAudience("podcast", listOf("f1"), emptyList(), listOf(GroupAudience.Choice(Member("jana", "Jana"), GroupState.ALL)))
            stub.client().saveGroupAudience(audience, allowed = setOf("jana")) { error("nothing to share") }
            assertTrue(stub.requests.isEmpty())
        }
    }
}
