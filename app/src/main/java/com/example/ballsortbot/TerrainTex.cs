using System;
using System.Threading.Tasks;
using UnityEngine;

public sealed class TerrainTexData
{
    public const int Size = 512;
    public const int Layers = 8;
    public readonly Color32[][] alb = new Color32[Layers][];
    public readonly Color32[][] nrm = new Color32[Layers][];
    public Color32[] macro, detail;
    public volatile bool done;
    public string error;
}

public static class TerrainTex
{
    static float Rf(System.Random r) { return (float)r.NextDouble(); }
    static Vector3 C(float r, float g, float b) { return new Vector3(r, g, b); }
    static Vector3 Mx(Vector3 a, Vector3 b, float t) { return a + (b - a) * t; }
    static float Sm(float a, float b, float x) { return TNoise.Smooth(a, b, x); }

    public static bool Supported(Shader sh)
    {
        return sh != null && sh.isSupported && SystemInfo.supports2DArrayTextures;
    }

    public static TerrainTexData Begin()
    {
        var d = new TerrainTexData();
        Task.Run(() =>
        {
            try
            {
                Parallel.For(0, TerrainTexData.Layers + 2, job =>
                {
                    if (job < TerrainTexData.Layers) BuildLayer(job, d);
                    else if (job == TerrainTexData.Layers) d.macro = BuildMacro();
                    else d.detail = BuildDetail();
                });
            }
            catch (Exception e) { d.error = e.Message; }
            d.done = true;
        });
        return d;
    }

    static void BuildLayer(int idx, TerrainTexData d)
    {
        int S = TerrainTexData.Size;
        var cv = new TexCanvas(S);
        var rough = new float[S * S];
        float str = 12f;
        switch (idx)
        {
            case 0: Turf(cv, rough); str = 10f; break;
            case 1: Moor(cv, rough); str = 10f; break;
            case 2: Sand(cv, rough); str = 14f; break;
            case 3: Shingle(cv, rough); str = 12f; break;
            case 4: Mud(cv, rough); str = 9f; break;
            case 5: Path(cv, rough); str = 11f; break;
            case 6: Rock(cv, rough); str = 13f; break;
            default: Litter(cv, rough); str = 10f; break;
        }
        Pack(cv, rough, str, out d.alb[idx], out d.nrm[idx]);
    }

    public static void Pack(TexCanvas cv, float[] rough, float str, out Color32[] alb, out Color32[] nrm)
    {
        int S = cv.S;
        alb = new Color32[S * S];
        nrm = new Color32[S * S];
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++)
            {
                int i = y * S + x;
                int xl = y * S + (x + S - 1) % S, xr = y * S + (x + 1) % S;
                int yd = ((y + S - 1) % S) * S + x, yu = ((y + 1) % S) * S + x;
                float dx = (cv.h[xr] - cv.h[xl]) * 0.5f * str;
                float dy = (cv.h[yu] - cv.h[yd]) * 0.5f * str;
                float l = Mathf.Sqrt(dx * dx + dy * dy + 1f);
                float nx = -dx / l, ny = -dy / l;
                float hh = Mathf.Clamp01(cv.h[i]);
                alb[i] = new Color32(B(cv.r[i]), B(cv.g[i]), B(cv.b[i]), B(hh));
                nrm[i] = new Color32(B(nx * 0.5f + 0.5f), B(ny * 0.5f + 0.5f), B(1f - rough[i]), B(0.35f + 0.85f * hh));
            }
    }

    static byte B(float v) { return (byte)(Mathf.Clamp01(v) * 255f + 0.5f); }

    static void Turf(TexCanvas cv, float[] rough)
    {
        int S = cv.S;
        var rs = new System.Random(11);
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++)
            {
                float u = (x + 0.5f) / S, v = (y + 0.5f) / S;
                float n1 = TNoise.Fbm(u, v, 4, 5, 11), n2 = TNoise.Fbm(u, v, 12, 3, 51), n3 = TNoise.Fbm(u, v, 3, 4, 91);
                Vector3 soil = Mx(C(0.075f, 0.062f, 0.045f), C(0.12f, 0.10f, 0.07f), n1);
                float moss = Sm(0.52f, 0.72f, n3 + 0.2f * (n2 - 0.5f));
                Vector3 c = Mx(soil, C(0.055f, 0.105f, 0.045f), moss * 0.75f);
                cv.Fill(y * S + x, c.x, c.y, c.z, 0.18f + 0.12f * n2 + 0.08f * n1);
            }
        float[,] lo = { { 0.040f, 0.085f, 0.030f }, { 0.050f, 0.100f, 0.040f }, { 0.070f, 0.085f, 0.035f }, { 0.095f, 0.075f, 0.040f }, { 0.030f, 0.070f, 0.035f } };
        float[,] hi = { { 0.150f, 0.230f, 0.075f }, { 0.190f, 0.260f, 0.090f }, { 0.250f, 0.250f, 0.100f }, { 0.290f, 0.215f, 0.100f }, { 0.110f, 0.190f, 0.080f } };
        int nb = S * S / 36;
        for (int i = 0; i < nb; i++)
        {
            float x = Rf(rs) * S, y = Rf(rs) * S, q = Rf(rs);
            int p = q < 0.3f ? 0 : q < 0.6f ? 1 : q < 0.75f ? 2 : q < 0.85f ? 3 : 4;
            float k = 0.8f + 0.4f * Rf(rs);
            cv.Blade(x, y, Rf(rs) * 6.283f, 18f + Rf(rs) * 34f, 2.2f + Rf(rs) * 1.8f, (Rf(rs) - 0.5f) * 1.6f,
                lo[p, 0] * k, lo[p, 1] * k, lo[p, 2] * k, hi[p, 0] * k, hi[p, 1] * k, hi[p, 2] * k, 0.3f + Rf(rs) * 0.15f, 0.6f + Rf(rs) * 0.4f);
        }
        int nc = S * S / 2200;
        for (int i = 0; i < nc; i++)
        {
            float x = Rf(rs) * S, y = Rf(rs) * S, a = Rf(rs) * 6.283f;
            for (int k = 0; k < 3; k++)
            {
                float aa = a + k * 2.09f;
                cv.Leaf(x + Mathf.Cos(aa) * 5f, y + Mathf.Sin(aa) * 5f, aa + 1.57f, 9f, 7f, 0.05f, 0.17f, 0.06f, 0.03f, 0.10f, 0.04f, 0.5f);
            }
        }
        for (int i = 0; i < rough.Length; i++) rough[i] = 0.85f - 0.1f * cv.h[i];
    }

    static void Moor(TexCanvas cv, float[] rough)
    {
        int S = cv.S;
        var rs = new System.Random(23);
        var flow = new float[S * S];
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++)
            {
                float u = (x + 0.5f) / S, v = (y + 0.5f) / S;
                float n1 = TNoise.Fbm(u, v, 4, 5, 23), n2 = TNoise.Fbm(u, v, 10, 3, 26);
                Vector3 c = Mx(C(0.10f, 0.082f, 0.050f), C(0.17f, 0.140f, 0.085f), n1);
                cv.Fill(y * S + x, c.x, c.y, c.z, 0.2f + 0.1f * n2);
                flow[y * S + x] = TNoise.Fbm(u, v, 3, 3, 32) * 12.566f;
            }
        float[,] lo = { { 0.12f, 0.09f, 0.045f }, { 0.10f, 0.08f, 0.04f }, { 0.07f, 0.07f, 0.035f }, { 0.11f, 0.06f, 0.045f } };
        float[,] hi = { { 0.36f, 0.30f, 0.15f }, { 0.30f, 0.24f, 0.11f }, { 0.22f, 0.21f, 0.09f }, { 0.30f, 0.16f, 0.10f } };
        int nb = S * S / 30;
        for (int i = 0; i < nb; i++)
        {
            float x = Rf(rs) * S, y = Rf(rs) * S, q = Rf(rs);
            float a = flow[((int)y % S) * S + ((int)x % S)] + (Rf(rs) - 0.5f);
            int p = q < 0.4f ? 0 : q < 0.7f ? 1 : q < 0.9f ? 2 : 3;
            float k = 0.8f + 0.4f * Rf(rs);
            cv.Blade(x, y, a, 26f + Rf(rs) * 44f, 2.0f + Rf(rs) * 1.6f, (Rf(rs) - 0.5f) * 1.2f,
                lo[p, 0] * k, lo[p, 1] * k, lo[p, 2] * k, hi[p, 0] * k, hi[p, 1] * k, hi[p, 2] * k, 0.3f + Rf(rs) * 0.2f, 0.6f + Rf(rs) * 0.4f);
        }
        int nh = S * S / 9000;
        for (int i = 0; i < nh; i++)
        {
            float x = Rf(rs) * S, y = Rf(rs) * S;
            for (int k = 0; k < 7; k++)
                cv.Blade(x, y, Rf(rs) * 6.283f, 8f + Rf(rs) * 8f, 2f, 0.5f, 0.08f, 0.04f, 0.05f, 0.32f, 0.16f, 0.26f, 0.7f, 0.9f);
        }
        for (int i = 0; i < rough.Length; i++) rough[i] = 0.9f - 0.1f * cv.h[i];
    }

    static void Sand(TexCanvas cv, float[] rough)
    {
        int S = cv.S;
        var rs = new System.Random(31);
        var hs = new float[S * S];
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++)
            {
                float u = (x + 0.5f) / S, v = (y + 0.5f) / S;
                float w = TNoise.Fbm(u, v, 3, 3, 31);
                float rip = 0.5f + 0.5f * Mathf.Sin((u * 5f + (w - 0.5f) * 1.6f + v) * 6.283f * 3f);
                float g1 = TNoise.Fbm(u, v, 96, 2, 35), g2 = TNoise.Gn(u, v, 200, 40);
                float h = 0.35f + 0.09f * rip + 0.22f * g1 + 0.14f * g2;
                float n = TNoise.Fbm(u, v, 6, 4, 51);
                Vector3 c = Mx(C(0.27f, 0.235f, 0.17f), C(0.36f, 0.32f, 0.235f), n) * ((0.88f + 0.24f * g2) * (0.92f + 0.12f * rip));
                cv.Fill(y * S + x, c.x, c.y, c.z, h);
                hs[y * S + x] = h;
            }
        int n1 = S * S / 900;
        for (int i = 0; i < n1; i++)
        {
            float x = Rf(rs) * S, y = Rf(rs) * S, k = 0.7f + 0.5f * Rf(rs);
            cv.Stamp(x, y, 0.8f + Rf(rs) * 1.2f, 0.30f * k, 0.28f * k, 0.24f * k, hs[((int)y % S) * S + ((int)x % S)] + 0.1f);
        }
        int n2 = S * S / 7000;
        for (int i = 0; i < n2; i++)
        {
            float x = Rf(rs) * S, y = Rf(rs) * S, k = 0.8f + 0.4f * Rf(rs);
            cv.Blade(x, y, Rf(rs) * 6.283f, 6f + Rf(rs) * 6f, 3.2f, 1f, 0.40f * k, 0.37f * k, 0.32f * k, 0.52f * k, 0.48f * k, 0.42f * k, 0.8f, 0.9f);
        }
        for (int i = 0; i < rough.Length; i++) rough[i] = 0.8f - 0.1f * cv.h[i];
    }

    static void Shingle(TexCanvas cv, float[] rough)
    {
        int S = cv.S;
        var rs = new System.Random(41);
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++)
            {
                float u = (x + 0.5f) / S, v = (y + 0.5f) / S;
                float gap = TNoise.Fbm(u, v, 30, 3, 140);
                Vector3 c = Mx(C(0.060f, 0.052f, 0.042f), C(0.115f, 0.10f, 0.08f), gap);
                cv.Fill(y * S + x, c.x, c.y, c.z, 0.04f + 0.06f * gap);
            }
        float[,] pal = { { 0.20f, 0.195f, 0.18f }, { 0.26f, 0.24f, 0.21f }, { 0.14f, 0.14f, 0.145f }, { 0.23f, 0.20f, 0.16f }, { 0.11f, 0.125f, 0.13f }, { 0.31f, 0.29f, 0.26f }, { 0.18f, 0.15f, 0.12f } };
        int n = S * S / 150;
        for (int i = 0; i < n; i++)
        {
            float x = Rf(rs) * S, y = Rf(rs) * S, rr = 4.5f + Mathf.Pow(Rf(rs), 1.6f) * 9.5f;
            int p = rs.Next(7);
            float kk = 0.75f + 0.5f * Rf(rs), el = 0.62f + 0.38f * Rf(rs);
            cv.Ellipse(x, y, rr, rr * el, Rf(rs) * 6.283f, pal[p, 0] * kk, pal[p, 1] * kk, pal[p, 2] * kk, 0.08f + rr * 0.03f + Rf(rs) * 0.1f, 0.18f + rr * 0.025f, 0.18f);
        }
        for (int i = 0; i < rough.Length; i++) rough[i] = 0.55f - 0.2f * cv.h[i];
    }

    static void Mud(TexCanvas cv, float[] rough)
    {
        int S = cv.S;
        var rs = new System.Random(51);
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++)
            {
                float u = (x + 0.5f) / S, v = (y + 0.5f) / S;
                float n1 = TNoise.Fbm(u, v, 4, 5, 51), n2 = TNoise.Fbm(u, v, 14, 4, 56), n3 = TNoise.Fbm(u, v, 40, 2, 58);
                float f1, f2, id;
                TNoise.Worley(u + 0.03f * (n1 - 0.5f), v + 0.03f * (n2 - 0.5f), 7, 71, out f1, out f2, out id);
                float crack = (1f - Sm(0f, 0.07f, f2 - f1)) * Sm(0.5f, 0.7f, n1);
                float h = 0.55f + 0.25f * n1 + 0.1f * n2 + 0.04f * n3 - 0.28f * crack;
                Vector3 c = Mx(C(0.040f, 0.034f, 0.024f), C(0.085f, 0.07f, 0.048f), n2);
                c = Mx(c, C(0.03f, 0.045f, 0.03f), Sm(0.55f, 0.75f, TNoise.Fbm(u, v, 3, 3, 91)) * 0.8f);
                c = c * ((0.85f + 0.3f * n3) * (1f - 0.5f * crack));
                cv.Fill(y * S + x, c.x, c.y, c.z, h);
            }
        int n = S * S / 4000;
        for (int i = 0; i < n; i++)
            cv.Blade(Rf(rs) * S, Rf(rs) * S, Rf(rs) * 6.283f, 14f + Rf(rs) * 16f, 3f, 0.6f, 0.05f, 0.05f, 0.025f, 0.17f, 0.16f, 0.07f, 0.75f, 0.95f);
        int m = S * S / 6000;
        for (int i = 0; i < m; i++)
            cv.Stamp(Rf(rs) * S, Rf(rs) * S, 1.5f + Rf(rs) * 2f, 0.06f, 0.07f, 0.07f, 0.72f);
        for (int i = 0; i < rough.Length; i++) rough[i] = 0.25f + 0.4f * cv.h[i];
    }

    static void Path(TexCanvas cv, float[] rough)
    {
        int S = cv.S;
        var rs = new System.Random(61);
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++)
            {
                float u = (x + 0.5f) / S, v = (y + 0.5f) / S;
                float n1 = TNoise.Fbm(u, v, 5, 5, 61), n2 = TNoise.Fbm(u, v, 30, 3, 64), n3 = TNoise.Gn(u, v, 128, 70);
                Vector3 c = Mx(C(0.12f, 0.095f, 0.065f), C(0.20f, 0.165f, 0.115f), n1) * ((0.85f + 0.3f * n2) * (0.9f + 0.2f * n3));
                float h = 0.30f + 0.22f * n1 + 0.15f * n2 + 0.1f * n3;
                float f1, f2, id;
                TNoise.Worley(u + 0.05f * (n1 - 0.5f), v + 0.05f * (n2 - 0.5f), 6, 111, out f1, out f2, out id);
                float crack = (1f - Sm(0f, 0.045f, f2 - f1)) * Sm(0.52f, 0.72f, n1);
                c = c * (1f - 0.5f * crack);
                cv.Fill(y * S + x, c.x, c.y, c.z, h - 0.22f * crack);
            }
        float[,] pal = { { 0.30f, 0.28f, 0.25f }, { 0.24f, 0.22f, 0.19f }, { 0.34f, 0.31f, 0.27f }, { 0.20f, 0.19f, 0.18f }, { 0.27f, 0.23f, 0.18f } };
        int n = S * S / 520;
        for (int i = 0; i < n; i++)
        {
            float x = Rf(rs) * S, y = Rf(rs) * S, rr = 2.5f + Rf(rs) * Rf(rs) * 7.5f;
            int p = rs.Next(5);
            float kk = 0.7f + 0.5f * Rf(rs);
            cv.Ellipse(x, y, rr, rr * (0.6f + 0.4f * Rf(rs)), Rf(rs) * 6.283f, pal[p, 0] * kk, pal[p, 1] * kk, pal[p, 2] * kk, 0.30f + Rf(rs) * 0.25f, 0.10f + rr * 0.02f, 0.2f);
        }
        int m = S * S / 5000;
        for (int i = 0; i < m; i++)
            cv.Blade(Rf(rs) * S, Rf(rs) * S, Rf(rs) * 6.283f, 10f + Rf(rs) * 14f, 1.8f, 0.4f, 0.15f, 0.12f, 0.05f, 0.34f, 0.28f, 0.13f, 0.8f, 0.95f);
        for (int i = 0; i < rough.Length; i++) rough[i] = 0.8f - 0.2f * cv.h[i];
    }

    static void Rock(TexCanvas cv, float[] rough)
    {
        int S = cv.S;
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++)
            {
                float u = (x + 0.5f) / S, v = (y + 0.5f) / S;
                float wv = TNoise.Fbm(u, v, 3, 3, 71), wu = TNoise.Fbm(u, v, 3, 3, 73);
                float str = Mathf.Sin((v * 11f + wv * 2.6f + 0.7f * TNoise.Fbm(u, v, 2, 2, 75)) * 6.283f) * 0.5f + 0.5f;
                float rid = 1f - Mathf.Abs(TNoise.Fbm(u, v, 5, 5, 81) * 2f - 1f);
                float rid2 = 1f - Mathf.Abs(TNoise.Fbm(u, v, 14, 4, 83) * 2f - 1f);
                float n2 = TNoise.Fbm(u, v, 22, 4, 91), n3 = TNoise.Fbm(u, v, 70, 3, 93);
                float f1, f2, id, g1, g2, gid;
                TNoise.Worley(u + 0.10f * (wv - 0.5f), v + 0.10f * (wu - 0.5f), 4, 101, out f1, out f2, out id);
                TNoise.Worley(u + 0.07f * (wu - 0.5f), v + 0.05f * (wv - 0.5f), 11, 111, out g1, out g2, out gid);
                float crack = (1f - Sm(0f, 0.05f, f2 - f1)) * 0.75f;
                float crack2 = (1f - Sm(0f, 0.035f, g2 - g1)) * Sm(0.5f, 0.75f, n2);
                float plate = 0.5f * id + 0.5f * gid;
                float h = 0.42f + 0.22f * rid + 0.12f * rid2 + 0.18f * str * Sm(0.3f, 0.7f, wv) + 0.07f * n2 + 0.03f * n3 + 0.08f * (plate - 0.5f) - 0.42f * crack - 0.2f * crack2;
                Vector3 c = Mx(C(0.11f, 0.11f, 0.12f), C(0.28f, 0.275f, 0.27f), rid * 0.5f + n2 * 0.35f + 0.15f * rid2) * ((0.82f + 0.15f * str) * (0.9f + 0.2f * plate));
                c = Mx(c, C(0.18f, 0.155f, 0.11f), Sm(0.5f, 0.7f, TNoise.Fbm(u, v, 4, 3, 121)) * 0.5f);
                float lich = Sm(0.60f, 0.70f, TNoise.Fbm(u, v, 12, 4, 131)) * Sm(0.42f, 0.58f, n2);
                c = Mx(c, C(0.21f, 0.24f, 0.155f), lich * 0.75f) * (1f - 0.65f * Mathf.Max(crack, crack2));
                cv.Fill(y * S + x, c.x, c.y, c.z, h);
                rough[y * S + x] = 0.75f - 0.2f * h;
            }
    }

    static void Litter(TexCanvas cv, float[] rough)
    {
        int S = cv.S;
        var rs = new System.Random(81);
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++)
            {
                float u = (x + 0.5f) / S, v = (y + 0.5f) / S;
                float n1 = TNoise.Fbm(u, v, 5, 4, 81), n2 = TNoise.Fbm(u, v, 20, 3, 84);
                Vector3 c = Mx(C(0.035f, 0.028f, 0.02f), C(0.075f, 0.058f, 0.04f), n1) * (0.8f + 0.4f * n2);
                cv.Fill(y * S + x, c.x, c.y, c.z, 0.1f + 0.1f * n1);
            }
        float[,] a = { { 0.17f, 0.095f, 0.04f }, { 0.22f, 0.14f, 0.05f }, { 0.12f, 0.075f, 0.04f }, { 0.26f, 0.19f, 0.07f }, { 0.09f, 0.09f, 0.04f }, { 0.15f, 0.06f, 0.035f } };
        int n = S * S / 140;
        for (int i = 0; i < n; i++)
        {
            float x = Rf(rs) * S, y = Rf(rs) * S, k = 0.7f + 0.5f * Rf(rs);
            int p = rs.Next(6);
            cv.Leaf(x, y, Rf(rs) * 6.283f, 18f + Rf(rs) * 22f, 8f + Rf(rs) * 9f, a[p, 0] * k, a[p, 1] * k, a[p, 2] * k, a[p, 0] * k * 0.45f, a[p, 1] * k * 0.45f, a[p, 2] * k * 0.5f, 0.25f + Rf(rs) * 0.6f);
        }
        int m = S * S / 900;
        for (int i = 0; i < m; i++)
            cv.Blade(Rf(rs) * S, Rf(rs) * S, Rf(rs) * 6.283f, 8f + Rf(rs) * 12f, 1.4f, 0.1f, 0.18f, 0.13f, 0.05f, 0.30f, 0.22f, 0.09f, 0.7f + Rf(rs) * 0.2f, 0.75f + Rf(rs) * 0.2f);
        int t = S * S / 7000;
        for (int i = 0; i < t; i++)
            cv.Blade(Rf(rs) * S, Rf(rs) * S, Rf(rs) * 6.283f, 40f + Rf(rs) * 50f, 3f, (Rf(rs) - 0.5f) * 0.4f, 0.09f, 0.065f, 0.04f, 0.15f, 0.11f, 0.07f, 0.9f, 0.95f);
        for (int i = 0; i < rough.Length; i++) rough[i] = 0.9f - 0.1f * cv.h[i];
    }

    static Color32[] BuildMacro()
    {
        const int S = 256;
        var px = new Color32[S * S];
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++)
            {
                float u = (x + 0.5f) / S, v = (y + 0.5f) / S;
                px[y * S + x] = new Color32(B(TNoise.Fbm(u, v, 3, 3, 201)), B(TNoise.Fbm(u, v, 9, 3, 211)), B(TNoise.Fbm(u, v, 27, 3, 221)), B(TNoise.Fbm(u, v, 6, 3, 231)));
            }
        return px;
    }

    static Color32[] BuildDetail()
    {
        const int S = 256;
        var h = new float[S * S];
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++)
            {
                float u = (x + 0.5f) / S, v = (y + 0.5f) / S;
                h[y * S + x] = 0.5f * TNoise.Fbm(u, v, 24, 3, 301) + 0.35f * TNoise.Gn(u, v, 96, 311) + 0.15f * TNoise.Gn(u, v, 160, 313);
            }
        var px = new Color32[S * S];
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++)
            {
                int i = y * S + x;
                float dx = (h[y * S + (x + 1) % S] - h[y * S + (x + S - 1) % S]) * 0.5f * 7f;
                float dy = (h[((y + 1) % S) * S + x] - h[((y + S - 1) % S) * S + x]) * 0.5f * 7f;
                float l = Mathf.Sqrt(dx * dx + dy * dy + 1f);
                px[i] = new Color32(B(-dx / l * 0.5f + 0.5f), B(-dy / l * 0.5f + 0.5f), B(0.25f + 0.5f * h[i]), B(h[i]));
            }
        return px;
    }

    public static Texture2DArray MakeArray(Color32[][] slices, bool srgb)
    {
        int S = TerrainTexData.Size;
        var arr = new Texture2DArray(S, S, slices.Length, TextureFormat.RGBA32, true, !srgb);
        arr.wrapMode = TextureWrapMode.Repeat;
        arr.filterMode = FilterMode.Trilinear;
        arr.anisoLevel = 4;
        for (int i = 0; i < slices.Length; i++) arr.SetPixels32(slices[i], i, 0);
        arr.Apply(true, true);
        return arr;
    }

    public static Texture2D MakeTex(Color32[] px, int size, bool srgb)
    {
        var t = new Texture2D(size, size, TextureFormat.RGBA32, true, !srgb);
        t.SetPixels32(px);
        t.wrapMode = TextureWrapMode.Repeat;
        t.filterMode = FilterMode.Trilinear;
        t.anisoLevel = 4;
        t.Apply(true, true);
        return t;
    }
}
