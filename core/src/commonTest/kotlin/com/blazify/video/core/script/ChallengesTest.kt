package com.blazify.video.core.script

import com.blazify.video.core.service.PlayerScript
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChallengesTest {

    /**
     * A tiny stand-in player, written for this test, with the same outline as
     * the real one: everything inside one function, and a link-rewriting
     * routine that reverses `n` and the signature.
     */
    private val player = """
        var _yt_player={};(function(g){var window=this;
        var Link=function(u){this.p={};var q=u.split("?")[1]||"";var self=this;
          q.split("&").forEach(function(kv){var a=kv.split("=");self.p[a[0]]=a[1]})};
        Link.prototype.set=function(k,v){this.p[k]=v};
        Link.prototype.get=function(k){return this.p[k]};
        var flip=function(s){return s.split("").reverse().join("")};
        var Qz;Qz=function(N,L,v){L=L===void 0?"":L;v=v===void 0?"":v;N=new Link(N,!0);N.set("alr","yes");N.p.n&&N.set("n",flip(N.p.n));v&&N.set(L,flip(v));return N};
        g.ready=!0;})(_yt_player);
    """.trimIndent()

    private val script = PlayerScript("test1234", player, 20727)

    private fun test(block: suspend () -> Unit) = runTest { withContext(Dispatchers.Default) { block() } }

    @Test
    fun findsTheRoutineByItsShape() {
        assertEquals("Qz", Challenges.findUrlRoutine(player))
        assertNull(Challenges.findUrlRoutine("var a=function(b){return b};"))
        val prepared = assertNotNull(Challenges.prepare(player))
        assertTrue(prepared.startsWith(Challenges.BROWSER_STAND_INS))
        assertTrue(";_yt_player.${Challenges.EXPORT}=Qz;})(_yt_player);" in prepared)
    }

    @Test
    fun solvesTheThrottlingChallenge() = test {
        ScriptRunner().use { runner ->
            val solved = assertNotNull(Challenges(runner).solve(script, "https://media.example/play?id=1&n=abcdef&x=2"))
            assertEquals("fedcba", solved.n)
            assertNull(solved.signature)
            assertEquals("https://media.example/play?id=1&n=fedcba&x=2", solved.applyTo("https://media.example/play?id=1&n=abcdef&x=2"))
        }
    }

    @Test
    fun solvesTheSignature() = test {
        ScriptRunner().use { runner ->
            val url = "https://media.example/play?id=1&n=abc"
            val solved = assertNotNull(Challenges(runner).solve(script, url, parameter = "sig", signature = "xyz="))
            assertEquals("=zyx", solved.signature)
            assertEquals("https://media.example/play?id=1&n=cba&sig=%3Dzyx", solved.applyTo(url, "sig"))
        }
    }

    @Test
    fun aScriptWithoutTheRoutineSolvesNothing() = test {
        ScriptRunner().use { runner ->
            val other = PlayerScript("other", "var _yt_player={};(function(g){})(_yt_player);", null)
            val challenges = Challenges(runner)
            assertFalse(challenges.canSolve(other))
            assertNull(challenges.solve(other, "https://media.example/play?n=abc"))
        }
    }

    @Test
    fun leavesEveryOtherParameterAsItWas() {
        val url = "https://media.example/play?sparams=ip%2Cid&n=old&lsig=A%3D%3D"
        assertEquals(
            "https://media.example/play?sparams=ip%2Cid&n=new&lsig=A%3D%3D",
            Challenges.Solved(n = "new").applyTo(url),
        )
    }
}
