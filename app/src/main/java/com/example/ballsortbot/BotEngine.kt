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
    private class Look(
        val shotOk: Boolean,
        val board: Board?,
        val next: Pair<Int, Int>? = null,
        val info: String = ""
    )

    @Volatile var running = false
        private set
    @Volatile var killAds = true
    @Volatile private var cancel = false
    @Volatile private var lastStatus = "Ready"
    @Volatile private var why = Why.NONE
    @Volatile private var failMsg = ""
    @Volatile private var active: Backend? = null
    @Volatile private var madeMoves = false
    @Volatile private var blank = false
    @Volatile private var lastSig = 0
    @Volatile private var lastInfo = ""

    @Volatile private var levelStart = -1
    @Volatile private var levelTarget = -1
    @Volatile private var levelLast = -1
    @Volatile private var levelMisses = 0

    private val logBuf = StringBuilder()
    private val maxRestarts = 40
    private val loadWaitMs = 60_000L
    private val maxHiddenMoves = 150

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

    private fun moveWait(sp: Speed, mv: IntArray?): Long {
        val balls = if (mv == null) 1 else mv[2].coerceAtLeast(1)
        return sp.moveWaitMs + slow * 80L + (balls - 1) * (sp.moveWaitMs / 3)
    }

    private fun waitForMove(sp: Speed, mv: IntArray?) {
        val full = moveWait(sp, mv)
        if (!bk().canSettle) {
            Thread.sleep(full)
            return
        }
        val t0 = SystemClock.uptimeMillis()
        val ok = bk().settle(full * 7 / 10, full * 2)
        if (!ok) {
            val rest = full - (SystemClock.uptimeMillis() - t0)
            if (rest > 0) Thread.sleep(rest)
        }
    }

    private fun waitForGame(maxMs: Long, firstWaitMs: Long): Boolean {
        val sp = Speeds.get(ctx)
        val t0 = SystemClock.uptimeMillis()
        var lastNote = t0
        sleepCancelable(firstWaitMs)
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
            if (lk.shotOk && b != null && b.balanced && b.selected < 0) return true
            val now = SystemClock.uptimeMillis()
            if (now - lastNote >= 8000) {
                lastNote = now
                say("Waiting for the game to load (${(now - t0) / 1000}s)...")
                if (lk.info.isNotEmpty()) log(lk.info)
            }
            sleepCancelable(600)
        }
        log("game did not become readable within ${maxMs / 1000}s")
        return false
    }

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

    private fun frameInfo(pix: IntArray, bw: Int, bh: Int): String {
        var n = 0
        var dark = 0
        var colour = 0
        var sum = 0L
        var sig = 17
        val step = 24
        var y = 0
        while (y < bh) {
            var x = 0
            while (x < bw) {
                val p = pix[y * bw + x]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val lum = (r * 30 + g * 59 + b * 11) / 100
                sum += lum
                n++
                if (lum < 14) dark++
                val mx = maxOf(r, g, b)
                val mn = minOf(r, g, b)
                if (mx > 100 && (mx - mn) * 100 >= mx * 45) colour++
                sig = sig * 31 + p
                x += step
            }
            y += step
        }
        if (n == 0) {
            blank = false
            return "frame ${bw}x$bh is empty"
        }
        val same = sig == lastSig
        lastSig = sig
        blank = dark * 100 / n >= 97
        val text = "unreadable frame ${bw}x$bh brightness=${sum / n} black=${dark * 100 / n}% " +
            "colourful=${colour * 100 / n}% sameAsPrevious=$same"
        lastInfo = text
        return text
    }

    private fun levelGoalOk(limit: Int): Boolean {
        val first = levelStart < 0
        val lo = if (first) 1 else levelLast
        val hi = if (first) 99999 else levelLast + 10 * (levelMisses + 1)
        say(if (first) "Reading the level number..." else "Checking the level number...")
        val cur = confirmLevel(lo, hi, 10)
        if (cancel) return false
        if (cur == null) {
            levelMisses++
            log("couldn't read the level number (miss $levelMisses)")
            if (first || levelMisses >= 3) {
                say("Couldn't read the level number - see LOG")
                host.alert(
                    "Couldn't read the level number",
                    "Turn on No limit in Settings to run without a level goal, or press LOG and send it."
                )
                return false
            }
            return true
        }
        levelMisses = 0
        levelLast = cur
        if (first) {
            levelStart = cur
            levelTarget = cur + limit
            say("Starting at level $cur - will stop at level $levelTarget")
            return true
        }
        if (cur >= levelTarget) {
            say("Reached level $cur - stopped after ${cur - levelStart} levels")
            host.alert("Level goal reached", lastStatus)
            return false
        }
        say("Level $cur (${cur - levelStart}/$limit done)")
        return true
    }

    private fun confirmLevel(lo: Int, hi: Int, attempts: Int): Int? {
        val sp = Speeds.get(ctx)
        var prev = -1
        for (i in 0 until attempts) {
            if (cancel) return null
            val lk = look(0, sp)
            val nx = lk.next
            if (nx != null) {
                say("Level complete - tapping Next...")
                bk().tap(nx.first, nx.second, sp.tapMs)
                sleepCancelable(1800)
                prev = -1
                continue
            }
            val bmp = bk().capture(sp.shotDelayMs)
            var v: Int? = null
            var raw = "no frame"
            if (bmp != null) {
                try {
                    val r = LevelReader.read(bmp)
                    v = r.level
                    raw = r.raw
                } catch (t: Throwable) {
                    raw = "error " + (t.message ?: t.javaClass.simpleName)
                } finally {
                    bmp.recycle()
                }
            }
            log("level number text: " + raw.replace('\n', '/') + " -> " + (v?.toString() ?: "none"))
            if (v != null && v >= lo && v <= hi) {
                if (v == prev) return v
                prev = v
            } else {
                prev = -1
            }
            sleepCancelable(700)
        }
        return null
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
        levelStart = -1
        levelTarget = -1
        levelLast = -1
        levelMisses = 0
        val limit = if (auto && !dry) LevelLimit.active(ctx) else 0
        if (limit > 0) log("level goal: $limit levels")

        if (use.kind == BackendKind.SHIZUKU) {
            say("Waiting for the game to load...")
            waitForGame(90_000L, 500L)
            if (cancel) {
                say("Stopped")
                return
            }
        }

        var fails = 0
        var restarts = 0
        var reloads = 0
        var idleRestarts = 0
        var needCheck = true
        while (true) {
            if (cancel) break
            if (limit > 0 && needCheck) {
                needCheck = false
                if (!levelGoalOk(limit)) {
                    if (cancel) say("Stopped")
                    return
                }
                if (cancel) break
            }
            val res = playLevel(dry)
            if (dry || cancel || res == Res.STOPPED) break
            if (res == Res.RESTART) {
                restarts++
                idleRestarts = if (madeMoves) 0 else idleRestarts + 1
                if (idleRestarts >= 3) {
                    say("Couldn't make a single move on this board, 3 times in a row (see LOG)")
                    host.alert("Gave up", lastStatus)
                    return
                }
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
            if (res == Res.FAILED && auto && why == Why.BOARD && !madeMoves) {
                fails++
                if (fails == 1) {
                    say("Can't read the board yet - giving the game time...")
                    waitForGame(45_000L, 1000L)
                    continue
                }
                reloads++
                if (reloads > 2) {
                    say("Board still unreadable after reopening the game twice (see LOG)")
                    if (lastInfo.isNotEmpty()) log(lastInfo)
                    host.alert("Can't read the board", lastStatus)
                    return
                }
                val target = pkg ?: use.gamePackage()
                if (target == null) {
                    say("Don't know which app to restart - pick it in the BallSort app")
                    host.alert("Can't reopen the game", lastStatus)
                    return
                }
                say("Board still unreadable - reopening the game ($reloads/2)...")
                if (!restartGame(target)) {
                    host.alert("Couldn't reopen the game", lastStatus)
                    return
                }
                waitForGame(loadWaitMs + 30_000L, 2000L)
                fails = 1
                continue
            }
            if (res == Res.FAILED && auto && why == Why.BOARD && fails >= 1) {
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
            reloads = 0
            idleRestarts = 0
            needCheck = true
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
                    waitForGame(loadWaitMs, 2000L)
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
        val target = pkg ?: bk().gamePackage()
        if (target == null) {
            say("Don't know which app to restart - pick it in the BallSort app")
            return false
        }
        if (!restartGame(target)) return false
        say("Waiting for the game to load...")
        waitForGame(loadWaitMs, 2000L)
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
        val info = if (board == null) frameInfo(pix, bw, bh) else ""
        return Look(true, board, next, info)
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
        val ok = bk().tap(b.first, b.second, sp.tapMs)
        if (ok) madeMoves = true
        return ok
    }

    private fun playLevel(dry: Boolean): Res {
        madeMoves = false
        say("Reading board...")
        var sp = Speeds.get(ctx)
        val l0 = lookStable(0, sp, 10, 1000, !dry)
        if (!l0.shotOk) return fail(Why.SCREENSHOT, "Screenshot failed")
        val first = l0.board
        if (first == null) {
            if (l0.info.isNotEmpty()) log(l0.info)
            return fail(
                Why.BOARD,
                if (blank) "Can't read the board - the screen is black" else "Can't read the board"
            )
        }
        var board: Board = first
        val levelCap = board.cap
        var plan: List<IntArray> = emptyList()
        var idx = 0
        var expected = ""
        var beforeKey = ""
        var replans = 0
        var noEffect = 0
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
                    say("Board is stuck - restarting the level")
                    log("board still unbalanced mid-level (a ball is missing/hidden) - restarting")
                    return Res.RESTART
                }
                return fail(Why.BOARD, "Colours unclear - use DRY to check")
            }

            if (!dry && Solver.legalMoves(board.state, board.cap, true).isEmpty()) {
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
                        if (Solver.canonical(board.state) == beforeKey) {
                            noEffect++
                            log("the last taps changed nothing on screen ($noEffect)")
                            focused = false
                            if (noEffect >= 3) {
                                return fail(Why.TAP, "Taps change nothing on the board - the game isn't reacting to taps")
                            }
                        }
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
                    noEffect = 0
                    onGood(sp, lastDone)
                }

                beforeKey = Solver.canonical(board.state)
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
