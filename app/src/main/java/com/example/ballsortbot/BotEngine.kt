package com.example.ballsortbot

import android.os.SystemClock
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BotEngine(private val ctx: Context, private val host: Host) {

    interface Host {
        fun status(text: String)
        fun running(on: Boolean)
        fun backend(kind: BackendKind): Backend?
        fun alert(title: String, text: String)
    }

    private enum class Res { DONE, FAILED, STOPPED, RESTART }
    private enum class Why { NONE, SCREENSHOT, BOARD, TAP, OTHER }
    private class Look(val shotOk: Boolean, val board: Board?, val next: Pair<Int, Int>? = null)

    @Volatile var running = false
        private set
    @Volatile var killAds = true
    @Volatile private var cancel = false
    @Volatile private var lastStatus = "Ready"
    @Volatile private var why = Why.NONE
    @Volatile private var failMsg = ""
    @Volatile private var active: Backend? = null

    private val logBuf = StringBuilder()
    private val maxRestarts = 40

    // Adaptive pacing: if a tap is ever lost (the game ignores taps during animations), every later
    // tap in a blind batch is off by one. After such a miss we verify more often and wait longer, then
    // speed back up gradually while everything keeps working.
    private var batchCap = Int.MAX_VALUE
    private var slow = 0
    private var goodStreak = 0

    private fun onMiss(sp: Speed, why: String) {
        batchCap = (minOf(batchCap, sp.verifyEvery) / 2).coerceAtLeast(1)
        slow = minOf(slow + 1, 3)
        goodStreak = 0
        log("missed tap ($why) - verifying every $batchCap move(s), +${slow * 40}ms between taps")
    }

    private fun onGood(sp: Speed, moves: Int) {
        goodStreak += moves
        if (goodStreak >= 16) {
            goodStreak = 0
            if (slow > 0) slow-- else if (batchCap < sp.verifyEvery) batchCap = minOf(sp.verifyEvery, batchCap * 2)
        }
    }

    /** Time for the animation after a move: longer when several balls moved at once. */
    private fun moveWait(sp: Speed, mv: IntArray?): Long {
        val balls = if (mv == null) 1 else mv[2].coerceAtLeast(1)
        return sp.moveWaitMs + slow * 80L + (balls - 1) * (sp.moveWaitMs / 3)
    }

    /**
     * Wait for a move's ball animation to finish. With Shizuku the screen is watched, so we continue as
     * soon as nothing moves any more (and wait longer than the preset if a big pour is still running).
     * Otherwise (or if watching fails) this is the plain fixed wait.
     */
    private fun waitForMove(sp: Speed, mv: IntArray?) {
        val full = moveWait(sp, mv)
        if (!bk().canSettle) {
            Thread.sleep(full)
            return
        }
        val t0 = SystemClock.uptimeMillis()
        val ok = bk().settle(full * 7 / 10, full * 2)   // never below 70% of the preset's wait
        if (!ok) {
            val rest = full - (SystemClock.uptimeMillis() - t0)
            if (rest > 0) Thread.sleep(rest)
        }
    }

    /** After reopening the game: carry on as soon as the board is readable instead of a fixed sleep. */
    private fun waitForGame(maxMs: Long) {
        val sp = Speeds.get(ctx)
        val t0 = SystemClock.uptimeMillis()
        sleepCancelable(2000L)
        while (!cancel && SystemClock.uptimeMillis() - t0 < maxMs) {
            val lk = look(0, sp)
            val nx = lk.next
            if (nx != null) {
                say("Level complete - tapping Next...")
                bk().tap(nx.first, nx.second, sp.tapMs)
                sleepCancelable(1800)
                continue
            }
            val b = lk.board
            if (lk.shotOk && b != null && b.balanced && b.selected < 0) return
            sleepCancelable(600)
        }
    }
    private val maxHiddenMoves = 150

    fun logText(): String = synchronized(logBuf) { logBuf.toString() }

    fun stop() {
        cancel = true
        say("Stopping...")
    }

    fun start(dry: Boolean, auto: Boolean) {
        if (running) {
            say("Already running (tap STOP)")
            return
        }
        running = true
        cancel = false
        why = Why.NONE
        failMsg = ""
        host.running(true)
        val kind = BackendPrefs.get(ctx)
        val r = Runnable {
            try {
                session(dry, auto, kind)
            } catch (t: Throwable) {
                say("Error: " + (t.message ?: t.javaClass.simpleName))
                host.alert("BallSort Bot stopped", lastStatus)
            } finally {
                running = false
                host.running(false)
            }
        }
        Thread(null, r, "ballsort-bot", 64L * 1024 * 1024).start()
    }

    private fun log(msg: String) {
        Log.d("BallSort", msg)
        synchronized(logBuf) {
            logBuf.append(SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()))
                .append(' ').append(msg).append('\n')
            if (logBuf.length > 30000) logBuf.delete(0, logBuf.length - 20000)
        }
    }

    private fun say(text: String) {
        log(text)
        lastStatus = text
        host.status(text)
    }

    private fun fail(w: Why, msg: String): Res {
        val extra = if (w == Why.SCREENSHOT || w == Why.TAP) active?.problem().orEmpty() else ""
        val full = if (extra.isNotEmpty()) "$msg ($extra)" else msg
        why = w
        failMsg = full
        say(full)
        return Res.FAILED
    }

    private fun failTitle(): String = when (why) {
        Why.SCREENSHOT -> "Can't take screenshots"
        Why.BOARD -> "Lost the board"
        Why.TAP -> "Taps are failing"
        else -> "Gave up"
    }

    private fun logBoard(b: Board) {
        val letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        val sb = StringBuilder("tubes:")
        for ((i, t) in b.state.withIndex()) {
            sb.append(' ').append(i + 1).append('=')
            if (t.isEmpty()) {
                sb.append('-')
            } else {
                for (c in t) sb.append(letters.getOrElse(c) { '?' })
            }
        }
        log(sb.toString())
        val pal = StringBuilder("colours:")
        for ((i, p) in b.palette.withIndex()) {
            pal.append(' ').append(letters.getOrElse(i) { '?' }).append('=')
                .append(String.format("#%02x%02x%02x", p[0], p[1], p[2]))
        }
        pal.append(" balanced=").append(b.balanced)
        log(pal.toString())
    }

    private fun bk(): Backend = active ?: throw IllegalStateException("no backend")

    private fun sleepCancelable(ms: Long) {
        var left = ms
        while (left > 0 && !cancel) {
            Thread.sleep(minOf(100L, left))
            left -= 100L
        }
    }

    private fun session(dry: Boolean, auto: Boolean, kind: BackendKind) {
        var chosen: Backend? = host.backend(kind)
        var pkg: String? = chosen?.gamePackage()
        var err: String? = if (chosen == null) {
            "Accessibility service isn't running - turn it on in Accessibility settings"
        } else {
            chosen.prepare(pkg, { say(it) }, { sleepCancelable(it) })
        }
        if (cancel) {
            say("Stopped")
            return
        }
        if (err != null && kind == BackendKind.SHIZUKU) {
            val shizukuErr: String = err
            say("Shizuku backend unavailable: $shizukuErr")
            val fb = host.backend(BackendKind.ACCESSIBILITY)
            if (fb == null) {
                err = "$shizukuErr | Accessibility service isn't running either"
            } else {
                val fpkg = fb.gamePackage()
                val ferr = fb.prepare(fpkg, { say(it) }, { sleepCancelable(it) })
                if (ferr == null) {
                    chosen = fb
                    pkg = fpkg
                    err = null
                    say("Shizuku unavailable - falling back to Accessibility on the main screen")
                    host.alert("Shizuku unavailable - using Accessibility", shizukuErr)
                } else {
                    err = "$shizukuErr | Accessibility fallback: $ferr"
                }
            }
        }
        val use = chosen
        if (err != null || use == null) {
            say(err ?: "No backend available")
            host.alert("Can't start", lastStatus)
            return
        }
        active = use
        log("=== start dry=$dry auto=$auto killAds=$killAds game=$pkg backend=${use.kind} ===")
        batchCap = Int.MAX_VALUE
        slow = 0
        goodStreak = 0

        var fails = 0
        var restarts = 0
        while (true) {
            if (cancel) break
            val res = playLevel(dry)
            if (dry || cancel || res == Res.STOPPED) break
            if (res == Res.RESTART) {
                restarts++
                if (restarts > maxRestarts) {
                    say("Giving up after $maxRestarts restarts (see LOG)")
                    host.alert("Restart limit reached", lastStatus)
                    return
                }
                say("Unsolvable - restarting the level ($restarts/$maxRestarts)...")
                if (!restartLevel(pkg)) {
                    host.alert("Couldn't restart the level", lastStatus)
                    return
                }
                continue
            }
            if (res == Res.FAILED && auto && why == Why.BOARD && fails >= 1) {
                // Second unreadable-board failure in a row: more retries won't help - restart the level.
                restarts++
                if (restarts > maxRestarts) {
                    say("Giving up after $maxRestarts restarts (see LOG)")
                    host.alert("Restart limit reached", lastStatus)
                    return
                }
                say("Board unreadable - restarting the level ($restarts/$maxRestarts)...")
                if (!restartLevel(pkg)) {
                    host.alert("Couldn't restart the level", lastStatus)
                    return
                }
                fails = 0
                continue
            }
            if (res == Res.FAILED) {
                fails++
                if (!auto || fails > 3) {
                    val reason = failMsg
                    if (auto) say("Giving up after 3 failed tries (see LOG)")
                    host.alert(failTitle(), reason)
                    return
                }
                say("Couldn't play that - retrying ($fails/3)...")
                sleepCancelable(2500)
                continue
            }
            fails = 0
            restarts = 0
            if (killAds) {
                val target = pkg ?: use.gamePackage()
                if (target == null) {
                    say("Level done, but I don't know which app to restart - pick it in the BallSort app")
                    host.alert("Can't skip the ad", lastStatus)
                    return
                }
                say("Level done - closing the game to skip the ad...")
                sleepCancelable(Speeds.get(ctx).adWaitMs)
                if (cancel) break
                if (!restartGame(target)) {
                    host.alert("Couldn't reopen the game", lastStatus)
                    return
                }
                if (auto) {
                    say("Waiting for the game to load...")
                    waitForGame(Config.RELAUNCH_WAIT_MS + 6000L)
                }
            } else if (auto) {
                say("Next level soon...")
                sleepCancelable(1500)
                lookStable(0, Speeds.get(ctx), 6, 1000, true)
            }
            if (!auto || cancel) break
        }
        if (cancel) say("Stopped")
    }

    private fun restartLevel(pkg: String?): Boolean {
        val sp = Speeds.get(ctx)
        val bmp = bk().capture(sp.shotDelayMs)
        if (bmp == null) {
            fail(Why.SCREENSHOT, "Screenshot failed")
            return false
        }
        val pt = findRestartButton(bmp)
            ?: Pair((bmp.width * 0.27).toInt(), (bmp.height * 0.875).toInt())
        log("restart button at ${pt.first},${pt.second}")
        say("Tapping restart level...")
        bk().tap(pt.first, pt.second, sp.tapMs)
        sleepCancelable(maxOf(2000L, sp.adWaitMs))
        if (cancel) return true
        // Restarting a level shows an ad, so always close and reopen the game afterwards
        // (independent of the KILL AD switch, which is about the end-of-level ad).
        val target = pkg ?: bk().gamePackage()
        if (target == null) {
            say("Don't know which app to restart - pick it in the BallSort app")
            return false
        }
        if (!restartGame(target)) return false
        say("Waiting for the game to load...")
        waitForGame(Config.RELAUNCH_WAIT_MS + 4000L)
        return true
    }

    private fun findRestartButton(bmp: Bitmap): Pair<Int, Int>? {
        val bw = bmp.width
        val bh = bmp.height
        val y0 = (bh * 0.80).toInt()
        val y1 = (bh * 0.93).toInt()
        val rows = y1 - y0
        if (rows <= 0) return null
        val pix = IntArray(bw * rows)
        bmp.getPixels(pix, 0, bw, 0, y0, bw, rows)
        val cc = IntArray(bw)
        val ys = LongArray(bw)
        var y = 0
        while (y < rows) {
            var x = 0
            while (x < bw) {
                val p = pix[y * bw + x]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                if (b >= 190 && r <= 110 && g in 60..170 && b - r >= 110) {
                    cc[x]++
                    ys[x] += y.toLong()
                }
                x += 2
            }
            y += 2
        }
        var start = -1
        var last = -1
        var gap = 0
        var x = 0
        while (x <= bw) {
            val on = x < bw && cc[x] >= 8
            if (on) {
                if (start < 0) start = x
                last = x
                gap = 0
            } else if (start >= 0) {
                gap += 2
                if (gap > 8 || x >= bw) {
                    val width = last - start
                    if (width >= bw * 0.12 && width <= bw * 0.30) {
                        var n = 0L
                        var sy = 0L
                        for (i in start..last) {
                            n += cc[i]
                            sy += ys[i]
                        }
                        if (n > 0) return Pair((start + last) / 2, y0 + (sy / n).toInt())
                    }
                    start = -1
                }
            }
            x += 2
        }
        return null
    }

    private fun restartGame(pkg: String): Boolean {
        say("Closing the game...")
        val err = bk().restartGame(pkg, { sleepCancelable(it) }, { log(it) })
        if (err != null) {
            say(err)
            return false
        }
        say("Game reopened")
        return true
    }

    private fun look(capHint: Int, sp: Speed): Look {
        val bmp = bk().capture(sp.shotDelayMs) ?: return Look(false, null)
        // One copy of the frame's pixels shared by both readers (a full-size frame is several MB).
        val bw = bmp.width
        val bh = bmp.height
        val pix = IntArray(bw * bh)
        bmp.getPixels(pix, 0, bw, 0, 0, bw, bh)
        bmp.recycle()
        val board = try {
            Vision.readPixels(pix, bw, bh, capHint)
        } catch (e: Exception) {
            log("read error: " + e)
            null
        }
        val next = try {
            Vision.findNextPixels(pix, bw, bh)
        } catch (e: Exception) {
            null
        }
        return Look(true, board, next)
    }

    private fun lookStable(capHint: Int, sp: Speed, attempts: Int, waitMs: Long, tapNext: Boolean = false): Look {
        var last = Look(false, null)
        for (i in 0 until attempts) {
            if (cancel) break
            last = look(capHint, sp)
            val nx = last.next
            if (tapNext && nx != null) {
                say("Level complete - tapping Next...")
                bk().tap(nx.first, nx.second, sp.tapMs)
                sleepCancelable(1800)
                continue
            }
            val b = last.board
            if (last.shotOk && b != null && b.balanced) return last
            if (i < attempts - 1) {
                say("Waiting for the board (${i + 1}/$attempts)...")
                sleepCancelable(waitMs)
            }
        }
        return last
    }

    private fun doMove(board: Board, mv: IntArray, sp: Speed): Boolean {
        val a = board.taps[mv[0]]
        val b = board.taps[mv[1]]
        if (!bk().tap(a.first, a.second, sp.tapMs)) return false
        Thread.sleep(sp.tapGapMs + slow * 40L)
        return bk().tap(b.first, b.second, sp.tapMs)
    }

    private fun playLevel(dry: Boolean): Res {
        say("Reading board...")
        var sp = Speeds.get(ctx)
        val l0 = lookStable(0, sp, 10, 1000, !dry)
        if (!l0.shotOk) return fail(Why.SCREENSHOT, "Screenshot failed")
        var board: Board = l0.board ?: return fail(Why.BOARD, "Can't read the board")
        val levelCap = board.cap
        var plan: List<IntArray> = emptyList()
        var idx = 0
        var expected = ""
        var replans = 0
        var focused = false
        val visited = HashSet<String>()
        var deselects = 0
        var hiddenMoves = 0
        var lastMv: IntArray? = null
        var lastDone = 0

        while (!cancel) {
            sp = Speeds.get(ctx)
            logBoard(board)

            if (board.selected < 0) {
                deselects = 0
            } else if (!dry) {
                deselects++
                if (deselects == 1) onMiss(sp, "ball left selected")
                if (deselects > 5) return fail(Why.OTHER, "Can't put the selected ball back")
                say("Ball left selected - putting it back...")
                log("lifted ball in tube ${board.selected + 1}; putting it back (try $deselects)")

                val tp = if (deselects % 2 == 1) board.taps[board.selected] else board.safe
                bk().tap(tp.first, tp.second, sp.tapMs)
                sleepCancelable(sp.moveWaitMs + 200)
                val again = look(levelCap, sp)
                val rb = again.board
                if (!again.shotOk || rb == null) {
                    return fail(
                        if (!again.shotOk) Why.SCREENSHOT else Why.BOARD,
                        "Board unreadable after putting the ball back"
                    )
                }
                board = rb
                continue
            }
            if (Solver.isSolved(board.state, board.cap)) {
                say("Level solved")
                return Res.DONE
            }
            if (!board.balanced && !dry) {
                val again = lookStable(levelCap, sp, 4, 600)
                val rb = again.board
                if (rb != null && rb.balanced) {
                    board = rb
                    continue
                }
                if (idx > 0 || hiddenMoves > 0 || lastDone > 0) {
                    // We already made moves on this level and the board still won't add up (a ball is
                    // stuck lifted or hidden, or taps got out of step). Waiting won't fix it - restart.
                    say("Board is stuck - restarting the level")
                    log("board still unbalanced mid-level (a ball is missing/hidden) - restarting")
                    return Res.RESTART
                }
                return fail(Why.BOARD, "Colours unclear - use DRY to check")
            }

            if (!dry && Solver.legalMoves(board.state, board.cap, true).isEmpty()) {
                // No legal move at all. Confirm with a fresh look first: a ball that is mid-animation
                // can briefly look like a dead end.
                sleepCancelable(1000)
                val chk = look(levelCap, sp)
                if (!chk.shotOk) return fail(Why.SCREENSHOT, "Screenshot failed")
                if (chk.next != null) {
                    say("Level finished")
                    return Res.DONE
                }
                val cb = chk.board ?: return fail(Why.BOARD, "Board unreadable while checking for a dead end")
                if (cb.balanced && cb.selected < 0 && !Solver.isSolved(cb.state, cb.cap) &&
                    Solver.legalMoves(cb.state, cb.cap, true).isEmpty()
                ) {
                    say("No moves left - restarting")
                    log("dead end: no legal moves")
                    return Res.RESTART
                }
                board = cb
                continue
            }

            var projected: List<List<Int>>

            if (board.hasHidden) {
                val hid = board.state.sumOf { t -> t.count { it < 0 } }
                if (dry) {
                    say("OK (hidden level): ${board.state.size} tubes, $hid hidden balls - plays move by move")
                    return Res.DONE
                }
                plan = emptyList()
                idx = 0
                if (!focused) {
                    bk().tap(board.safe.first, board.safe.second, sp.tapMs)
                    sleepCancelable(600)
                    focused = true
                }
                hiddenMoves++
                if (hiddenMoves > maxHiddenMoves) {
                    say("Too many moves without finishing")
                    return Res.RESTART
                }
                say("Hidden level ($hid left) - thinking...")
                log(HiddenPlanner.describe(board.state, board.cap))
                visited.add(Solver.canonical(board.state))
                val ranked = HiddenPlanner.rank(board.state, board.cap)
                var mv: IntArray? = null
                for (c in ranked) {
                    if (visited.add(Solver.canonical(Solver.applyMove(board.state, c)))) {
                        mv = c
                        break
                    }
                }
                if (mv == null) {
                    say("Stuck - no new move to try")
                    return Res.RESTART
                }
                log("hidden-level move: ${mv[0] + 1}>${mv[1] + 1}")
                say("Move ${mv[0] + 1} > ${mv[1] + 1} ($hid hidden)")
                if (cancel) break
                lastMv = mv
                if (!doMove(board, mv, sp)) return fail(Why.TAP, "Tap failed")
                projected = Solver.applyMove(board.state, mv)
            } else {
                if (plan.isEmpty() || idx >= plan.size || Solver.canonical(board.state) != expected) {
                    if (plan.isNotEmpty()) {
                        replans++
                        log("board differs from the plan - replanning ($replans)")
                        onMiss(sp, "board differs from the plan")
                        if (replans > Config.MAX_REPLANS) return fail(Why.BOARD, "Lost track of the board")
                    }
                    val sol = Solver.solve(board.state, board.cap)
                    if (sol == null) {
                        say("No solution found")
                        return Res.RESTART
                    }
                    plan = sol
                    idx = 0
                    val info = "${board.state.size} tubes, ${board.palette.size} colours, ${sol.size} moves"
                    log("plan: " + sol.joinToString(" ") { "${it[0] + 1}>${it[1] + 1}" })
                    if (dry) {
                        say((if (board.balanced) "OK: " else "WARNING colours: ") + info)
                        return Res.DONE
                    }
                    say("Playing: $info")
                    if (!focused) {
                        bk().tap(board.safe.first, board.safe.second, sp.tapMs)
                        sleepCancelable(600)
                        focused = true
                    }
                } else {
                    replans = 0
                    onGood(sp, lastDone)
                }

                projected = board.state
                var done = 0
                val batch = minOf(sp.verifyEvery, batchCap)
                while (idx < plan.size && done < batch && !cancel) {
                    val mv = plan[idx]
                    say("Move ${idx + 1}/${plan.size}")
                    lastMv = mv
                    if (!doMove(board, mv, sp)) return fail(Why.TAP, "Tap failed")
                    projected = Solver.applyMove(projected, mv)
                    idx++
                    done++
                    if (idx < plan.size && done < batch) waitForMove(sp, mv)
                }
                lastDone = done
                if (cancel) break
                expected = Solver.canonical(projected)
            }

            waitForMove(sp, lastMv)
            val lk = look(levelCap, sp)
            if (!lk.shotOk) return fail(Why.SCREENSHOT, "Screenshot failed")
            val nb = lk.board

            if (lk.next != null ||
                (Solver.isSolved(projected, board.cap) && (nb == null || !nb.balanced))
            ) {
                say("Level finished")
                return Res.DONE
            }
            if (nb == null) return fail(Why.BOARD, "Board unreadable mid-level (popup?)")
            board = nb
        }
        return Res.STOPPED
    }
}
