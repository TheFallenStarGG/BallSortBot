using System;
using System.Threading.Tasks;
using UnityEngine;

public sealed class FloraTexData
{
    public const int Atlas = 2048;
    public const int Tile = 512;
    public const int Bark = 512;
    public Color32[] atlas = new Color32[Atlas * Atlas];
    public Color32[][] barkA = new Color32[3][];
    public Color32[][] barkN = new Color32[3][];
    public volatile bool done;
    public string error;
}

public static class FloraTex
{
    public const int TGrass = 0, TDry = 1, TReed = 2, TFern = 3, THeather = 4, TFlower = 5, TLeaf = 6, TPine = 7, TBirch = 8, TBramble = 9, TGorse = 10, TCattail = 11;

    static float Rf(System.Random r) { return (float)r.NextDouble(); }
    static float Lr(float a, float b, float t) { return a + (b - a) * t; }

    public static Vector4 TileRect(int idx)
    {
        float s = 1f / 4f;
        float inset = 0.5f / FloraTex_AtlasSize;
        return new Vector4((idx % 4) * s + inset, (idx / 4) * s + inset, s - 2f * inset, s - 2f * inset);
    }

    const float FloraTex_AtlasSize = FloraTexData.Atlas;

    public static FloraTexData Begin()
    {
        var d = new FloraTexData();
        Task.Run(() =>
        {
            try
            {
                Parallel.For(0, 15, job =>
                {
                    if (job < 12) BuildTile(job, d);
                    else BuildBark(job - 12, d);
                });
            }
            catch (Exception e) { d.error = e.Message; }
            d.done = true;
        });
        return d;
    }

    static void BuildTile(int idx, FloraTexData d)
    {
        int S = FloraTexData.Tile;
        var cv = new TexCanvas(S);
        float br = 0.10f, bg = 0.15f, bb = 0.06f;
        if (idx == TDry) { br = 0.28f; bg = 0.22f; bb = 0.10f; }
        else if (idx == TLeaf || idx == TBirch) { br = 0.26f; bg = 0.18f; bb = 0.07f; }
        else if (idx == TFlower) { br = 0.30f; bg = 0.30f; bb = 0.34f; }
        else if (idx == THeather) { br = 0.16f; bg = 0.10f; bb = 0.14f; }
        for (int i = 0; i < S * S; i++) { cv.r[i] = br; cv.g[i] = bg; cv.b[i] = bb; }
        var rs = new System.Random(500 + idx * 17);
        switch (idx)
        {
            case TGrass: Clump(cv, rs, 38, 250f, 440f, 0.04f, 0.09f, 0.03f, 0.17f, 0.27f, 0.08f, 8f, 13f, 0.9f); break;
            case TDry: Clump(cv, rs, 34, 230f, 420f, 0.12f, 0.09f, 0.04f, 0.40f, 0.33f, 0.16f, 7f, 12f, 1.0f); break;
            case TReed: Clump(cv, rs, 22, 330f, 490f, 0.06f, 0.09f, 0.03f, 0.26f, 0.30f, 0.10f, 6f, 10f, 0.5f); break;
            case TFern: Fern(cv, rs); break;
            case THeather: Heather(cv, rs); break;
            case TFlower: Flowers(cv, rs); break;
            case TLeaf: Twig(cv, rs, 15, 120f, 170f, 70f, 105f, 0.30f, 0.20f, 0.07f, 0.18f, 0.12f, 0.05f, 0.5f); break;
            case TPine: Pine(cv, rs); break;
            case TBirch: Twig(cv, rs, 24, 70f, 100f, 46f, 70f, 0.36f, 0.34f, 0.10f, 0.20f, 0.19f, 0.06f, 0.7f); break;
            case TBramble: Bramble(cv, rs); break;
            case TGorse: Gorse(cv, rs); break;
            default: Cattail(cv, rs); break;
        }
        int tx = (idx % 4) * FloraTexData.Tile, ty = (idx / 4) * FloraTexData.Tile;
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++)
            {
                int i = y * S + x;
                float a = Mathf.Clamp01(cv.a[i] * 1.15f);
                d.atlas[(ty + y) * FloraTexData.Atlas + tx + x] = new Color32(Bt(cv.r[i]), Bt(cv.g[i]), Bt(cv.b[i]), Bt(a));
            }
    }

    static byte Bt(float v) { return (byte)(Mathf.Clamp01(v) * 255f + 0.5f); }

    static void Clump(TexCanvas cv, System.Random rs, int blades, float lmin, float lmax, float r0, float g0, float b0, float r1, float g1, float b1, float wmin, float wmax, float spread)
    {
        for (int i = 0; i < blades; i++)
        {
            float x = 256f + (Rf(rs) - 0.5f) * 110f * spread, y = 14f + Rf(rs) * 20f;
            float ang = 1.5708f + (Rf(rs) - 0.5f) * 1.1f * spread + (x - 256f) * 0.004f;
            float k = 0.75f + 0.5f * Rf(rs);
            float ln = lmin + Rf(rs) * (lmax - lmin);
            cv.Blade(x, y, ang, ln, wmin + Rf(rs) * (wmax - wmin), (Rf(rs) - 0.5f) * 1.5f,
                r0 * k, g0 * k, b0 * k, r1 * k, g1 * k, b1 * k, 0.1f + i * 0.02f, 0.2f + i * 0.02f);
        }
    }

    static void Fern(TexCanvas cv, System.Random rs)
    {
        int steps = 70;
        float px = 256f, py = 8f;
        for (int k = 0; k < steps; k++)
        {
            float t = k / (float)steps, t2 = (k + 1) / (float)steps;
            float ax = 256f + 70f * t * t * t - 40f * t, ay = 8f + 470f * Mathf.Pow(t, 0.9f) - 70f * t * t;
            float bx = 256f + 70f * t2 * t2 * t2 - 40f * t2, by = 8f + 470f * Mathf.Pow(t2, 0.9f) - 70f * t2 * t2;
            float ang = Mathf.Atan2(by - ay, bx - ax);
            cv.Stamp(ax, ay, 2.6f * (1f - t * 0.6f), 0.07f, 0.16f, 0.05f, 0.9f);
            if (k < 4 || k % 2 != 0) { px = bx; py = by; continue; }
            float pl = 150f * Mathf.Sin(Mathf.PI * Mathf.Pow(t, 0.65f)) + 14f;
            for (int s = -1; s <= 1; s += 2)
            {
                float pa = ang + s * (1.15f - 0.3f * t);
                float kk = 0.8f + 0.4f * Rf(rs);
                cv.Leaf(ax + Mathf.Cos(pa) * pl * 0.5f, ay + Mathf.Sin(pa) * pl * 0.5f, pa, pl, pl * 0.26f, 0.07f * kk, 0.17f * kk, 0.05f * kk, 0.04f, 0.10f, 0.03f, 0.2f + t * 0.3f);
            }
            px = bx; py = by;
        }
    }

    static void Heather(TexCanvas cv, System.Random rs)
    {
        for (int i = 0; i < 9; i++)
        {
            float x = 256f + (Rf(rs) - 0.5f) * 60f, a = 1.5708f + (Rf(rs) - 0.5f) * 1.0f, ln = 260f + Rf(rs) * 190f;
            cv.Blade(x, 10f, a, ln, 7f, (Rf(rs) - 0.5f) * 0.8f, 0.10f, 0.07f, 0.05f, 0.18f, 0.12f, 0.09f, 0.2f, 0.4f);
            float cx = x + Mathf.Cos(a) * ln * 0.75f, cy = 10f + Mathf.Sin(a) * ln * 0.75f;
            for (int k = 0; k < 40; k++)
            {
                float t = Rf(rs);
                float fx = x + Mathf.Cos(a) * ln * (0.35f + 0.65f * t) + (Rf(rs) - 0.5f) * 36f;
                float fy = 10f + Mathf.Sin(a) * ln * (0.35f + 0.65f * t) + (Rf(rs) - 0.5f) * 30f;
                if (fx < 20f || fx > 492f || fy < 10f || fy > 500f) continue;
                if (k % 3 == 0) cv.Blade(fx, fy, a + (Rf(rs) - 0.5f) * 1.5f, 30f, 4f, 0.3f, 0.05f, 0.11f, 0.04f, 0.12f, 0.20f, 0.07f, 0.5f, 0.6f);
                else cv.Stamp(fx, fy, 3f + Rf(rs) * 3f, 0.42f + 0.2f * Rf(rs), 0.14f, 0.34f + 0.2f * Rf(rs), 0.7f + Rf(rs) * 0.2f);
            }
        }
    }

    static void Flowers(TexCanvas cv, System.Random rs)
    {
        for (int i = 0; i < 6; i++)
        {
            float x = 256f + (Rf(rs) - 0.5f) * 280f, a = 1.5708f + (Rf(rs) - 0.5f) * 0.4f, ln = 200f + Rf(rs) * 220f;
            cv.Blade(x, 8f, a, ln, 5f, (Rf(rs) - 0.5f) * 0.6f, 0.05f, 0.12f, 0.04f, 0.10f, 0.20f, 0.07f, 0.2f, 0.3f);
            float fx = x + Mathf.Cos(a) * ln * 0.72f, fy = 8f + Mathf.Sin(a) * ln * 0.72f;
            if (fx < 60f || fx > 450f || fy > 450f) continue;
            float pr = 0.55f + 0.35f * Rf(rs), pg = 0.5f + 0.3f * Rf(rs), pbb = 0.7f + 0.25f * Rf(rs);
            for (int p = 0; p < 6; p++)
            {
                float pa = p * 1.047f + Rf(rs) * 0.2f;
                cv.Leaf(fx + Mathf.Cos(pa) * 16f, fy + Mathf.Sin(pa) * 16f, pa, 34f, 20f, pr, pg, pbb, pr * 0.7f, pg * 0.6f, pbb * 0.8f, 0.6f);
            }
            cv.Stamp(fx, fy, 6f, 0.55f, 0.45f, 0.10f, 0.9f);
        }
    }

    static void Twig(TexCanvas cv, System.Random rs, int leaves, float lmin, float lmax, float wmin, float wmax, float r0, float g0, float b0, float r1, float g1, float b1, float spread)
    {
        float tx = 256f, ty = 10f;
        float ang = 1.5708f;
        for (int k = 0; k < 28; k++)
        {
            float nx = tx + Mathf.Cos(ang) * 16f, ny = ty + Mathf.Sin(ang) * 16f;
            cv.Blade(tx, ty, ang, 18f, 5f * (1f - k / 40f), 0f, 0.10f, 0.07f, 0.04f, 0.10f, 0.07f, 0.04f, 0.1f, 0.12f);
            tx = nx; ty = ny;
            ang += (Rf(rs) - 0.5f) * 0.12f;
            if (k > 2 && k % 2 == 0 && leaves > 0)
            {
                leaves--;
                for (int s = -1; s <= 1; s += 2)
                {
                    float la = ang + s * (0.5f + Rf(rs) * 0.7f * spread);
                    float ln = lmin + Rf(rs) * (lmax - lmin), wd = wmin + Rf(rs) * (wmax - wmin);
                    float kk = 0.7f + 0.6f * Rf(rs);
                    cv.Leaf(tx + Mathf.Cos(la) * ln * 0.5f, ty + Mathf.Sin(la) * ln * 0.5f, la, ln, wd, r0 * kk, g0 * kk, b0 * kk, r1 * kk, g1 * kk, b1 * kk, 0.2f + k * 0.02f);
                }
            }
            if (ty > 470f) break;
        }
    }

    static void Pine(TexCanvas cv, System.Random rs)
    {
        cv.Blade(256f, 6f, 1.5708f, 480f, 7f, 0.12f, 0.12f, 0.08f, 0.05f, 0.14f, 0.09f, 0.06f, 0.1f, 0.12f);
        for (int i = 0; i < 130; i++)
        {
            float t = 0.04f + 0.94f * Rf(rs);
            float sx = 256f + 0.12f * 480f * t * t * 0.3f, sy = 6f + 480f * t;
            float s = (i % 2 == 0) ? 1f : -1f;
            float a = 1.5708f + s * (0.55f + Rf(rs) * 0.65f);
            float ln = (120f + Rf(rs) * 70f) * (1f - t * 0.6f);
            float k = 0.75f + 0.5f * Rf(rs);
            cv.Blade(sx, sy, a, ln, 3.2f, (Rf(rs) - 0.5f) * 0.3f, 0.05f * k, 0.11f * k, 0.05f * k, 0.13f * k, 0.25f * k, 0.10f * k, 0.3f + t * 0.4f, 0.5f + t * 0.4f);
        }
    }

    static void Bramble(TexCanvas cv, System.Random rs)
    {
        cv.Blade(256f, 6f, 1.5708f, 300f, 8f, 0.3f, 0.20f, 0.08f, 0.06f, 0.15f, 0.07f, 0.06f, 0.1f, 0.12f);
        for (int g = 0; g < 4; g++)
        {
            float cx = 256f + (g % 2 == 0 ? -1f : 1f) * (30f + Rf(rs) * 60f), cy = 120f + g * 95f;
            for (int p = 0; p < 5; p++)
            {
                float pa = 1.5708f + (p - 2) * 0.62f + (Rf(rs) - 0.5f) * 0.2f;
                float ln = (p == 2 ? 130f : 100f) + Rf(rs) * 25f;
                float kk = 0.75f + 0.5f * Rf(rs);
                cv.Leaf(cx + Mathf.Cos(pa) * ln * 0.5f, cy + Mathf.Sin(pa) * ln * 0.5f, pa, ln, ln * 0.55f, 0.08f * kk, 0.19f * kk, 0.06f * kk, 0.05f, 0.11f, 0.04f, 0.2f + g * 0.1f);
            }
        }
    }

    static void Gorse(TexCanvas cv, System.Random rs)
    {
        for (int i = 0; i < 70; i++)
        {
            float x = 256f + (Rf(rs) - 0.5f) * 220f, y = 10f + Rf(rs) * 60f;
            float a = 1.5708f + (Rf(rs) - 0.5f) * 1.6f;
            float k = 0.75f + 0.5f * Rf(rs);
            cv.Blade(x, y, a, 170f + Rf(rs) * 260f, 4f, (Rf(rs) - 0.5f) * 0.6f, 0.06f * k, 0.13f * k, 0.04f * k, 0.12f * k, 0.24f * k, 0.07f * k, 0.1f + i * 0.01f, 0.3f + i * 0.01f);
        }
        for (int i = 0; i < 26; i++)
        {
            float x = 120f + Rf(rs) * 270f, y = 120f + Rf(rs) * 330f;
            cv.Stamp(x, y, 4f + Rf(rs) * 3f, 0.62f, 0.50f, 0.06f, 1.2f);
        }
    }

    static void Cattail(TexCanvas cv, System.Random rs)
    {
        for (int i = 0; i < 7; i++)
        {
            float x = 256f + (Rf(rs) - 0.5f) * 120f, a = 1.5708f + (Rf(rs) - 0.5f) * 0.5f, ln = 380f + Rf(rs) * 110f;
            cv.Blade(x, 8f, a, ln, 7f, (Rf(rs) - 0.5f) * 0.9f, 0.06f, 0.10f, 0.03f, 0.20f, 0.27f, 0.09f, 0.1f, 0.2f);
        }
        for (int i = 0; i < 3; i++)
        {
            float x = 256f + (i - 1) * 55f, top = 340f + Rf(rs) * 60f;
            cv.Blade(x, 8f, 1.5708f, top, 4.5f, 0f, 0.07f, 0.11f, 0.04f, 0.14f, 0.2f, 0.07f, 0.4f, 0.45f);
            cv.Ellipse(x, top + 28f, 9f, 40f, 1.5708f, 0.20f, 0.11f, 0.06f, 0.8f, 0.2f, 0.25f);
            cv.Blade(x, top + 66f, 1.5708f, 40f, 2f, 0f, 0.12f, 0.1f, 0.05f, 0.2f, 0.17f, 0.1f, 0.9f, 0.95f);
        }
    }

    static float Gn2(float u, float v, int pu, int pv, int seed)
    {
        float X = u * pu, Y = v * pv;
        int ix = Mathf.FloorToInt(X), iy = Mathf.FloorToInt(Y);
        float fx = X - ix, fy = Y - iy;
        float n00 = Gd(ix, iy, fx, fy, pu, pv, seed), n10 = Gd(ix + 1, iy, fx - 1f, fy, pu, pv, seed);
        float n01 = Gd(ix, iy + 1, fx, fy - 1f, pu, pv, seed), n11 = Gd(ix + 1, iy + 1, fx - 1f, fy - 1f, pu, pv, seed);
        float ux = fx * fx * fx * (fx * (fx * 6f - 15f) + 10f), uy = fy * fy * fy * (fy * (fy * 6f - 15f) + 10f);
        float r = (n00 * (1f - ux) + n10 * ux) * (1f - uy) + (n01 * (1f - ux) + n11 * ux) * uy;
        return Mathf.Clamp01(r * 0.7071f + 0.5f);
    }

    static float Gd(int cx, int cy, float dx, float dy, int pu, int pv, int seed)
    {
        int wx = ((cx % pu) + pu) % pu, wy = ((cy % pv) + pv) % pv;
        float a = TNoise.H01(wx, wy, seed) * 6.2831853f;
        return Mathf.Cos(a) * dx + Mathf.Sin(a) * dy;
    }

    static float Fb2(float u, float v, int pu, int pv, int oct, int seed)
    {
        float t = 0f, a = 1f, tot = 0f;
        for (int k = 0; k < oct; k++)
        {
            t += Gn2(u, v, pu << k, pv << k, seed + k * 5) * a;
            tot += a; a *= 0.5f;
        }
        return t / tot;
    }

    static void BuildBark(int kind, FloraTexData d)
    {
        int S = FloraTexData.Bark;
        var cv = new TexCanvas(S);
        var rough = new float[S * S];
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++)
            {
                float u = (x + 0.5f) / S, v = (y + 0.5f) / S;
                float h, cr, cg, cb;
                if (kind == 0)
                {
                    float w = Fb2(u, v, 3, 2, 2, 600);
                    float ridge = 1f - Mathf.Abs(Fb2(u + (w - 0.5f) * 0.05f, v, 14, 3, 3, 610) * 2f - 1f);
                    float fine = Fb2(u, v, 40, 6, 3, 620);
                    float cross = Fb2(u, v, 6, 22, 2, 630);
                    h = 0.2f + 0.55f * Mathf.Pow(ridge, 1.6f) * (0.6f + 0.4f * fine) - 0.25f * Mathf.Clamp01((cross - 0.62f) * 4f);
                    float t = Mathf.Clamp01(h);
                    cr = Lr(0.05f, 0.21f, t) * (0.85f + 0.3f * fine); cg = Lr(0.042f, 0.18f, t) * (0.85f + 0.3f * fine); cb = Lr(0.035f, 0.14f, t) * (0.9f + 0.2f * fine);
                    float lich = TNoise.Smooth(0.62f, 0.7f, TNoise.Fbm(u, v, 5, 4, 640)) * t;
                    cr = Lr(cr, 0.20f, lich * 0.6f); cg = Lr(cg, 0.24f, lich * 0.6f); cb = Lr(cb, 0.15f, lich * 0.6f);
                    rough[y * S + x] = 0.85f;
                }
                else if (kind == 1)
                {
                    float m = TNoise.Fbm(u, v, 5, 4, 650);
                    float band = Fb2(u, v, 2, 36, 2, 660);
                    float mark = TNoise.Smooth(0.58f, 0.72f, band + (m - 0.5f) * 0.3f);
                    float peel = Fb2(u, v, 4, 14, 3, 670);
                    h = 0.5f + 0.2f * m + 0.2f * Mathf.Clamp01((peel - 0.55f) * 4f) - 0.3f * mark;
                    float t = 0.74f + 0.26f * m;
                    cr = 0.60f * t; cg = 0.58f * t; cb = 0.52f * t;
                    cr = Lr(cr, 0.07f, mark * 0.9f); cg = Lr(cg, 0.065f, mark * 0.9f); cb = Lr(cb, 0.06f, mark * 0.9f);
                    rough[y * S + x] = 0.7f;
                }
                else
                {
                    float w = Fb2(u, v, 3, 3, 2, 680);
                    float plates = Fb2(u + (w - 0.5f) * 0.1f, v, 7, 5, 3, 690);
                    float cr2 = 1f - TNoise.Smooth(0f, 0.12f, Mathf.Abs(Fb2(u, v + (w - 0.5f) * 0.06f, 8, 4, 2, 700) - 0.5f));
                    float fine = Fb2(u, v, 30, 20, 3, 710);
                    h = 0.3f + 0.45f * plates + 0.1f * fine - 0.35f * cr2;
                    float t = Mathf.Clamp01(plates * 1.2f);
                    cr = Lr(0.16f, 0.34f, t) * (0.85f + 0.3f * fine); cg = Lr(0.09f, 0.21f, t) * (0.85f + 0.3f * fine); cb = Lr(0.07f, 0.14f, t) * (0.85f + 0.3f * fine);
                    cr *= 1f - 0.6f * cr2; cg *= 1f - 0.6f * cr2; cb *= 1f - 0.6f * cr2;
                    rough[y * S + x] = 0.8f;
                }
                cv.Fill(y * S + x, cr, cg, cb, h);
            }
        TerrainTex.Pack(cv, rough, 8f, out d.barkA[kind], out d.barkN[kind]);
    }

    public static Texture2D MakeAtlas(FloraTexData d)
    {
        var t = new Texture2D(FloraTexData.Atlas, FloraTexData.Atlas, TextureFormat.RGBA32, true, false);
        t.SetPixels32(d.atlas);
        t.wrapMode = TextureWrapMode.Clamp;
        t.filterMode = FilterMode.Trilinear;
        t.anisoLevel = 4;
        t.Apply(true, true);
        return t;
    }
}
