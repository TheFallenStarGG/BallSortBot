using UnityEngine;

public static class TNoise
{
    public static uint Hash(int x, int y, int s)
    {
        unchecked
        {
            uint h = (uint)x * 374761393u + (uint)y * 668265263u + (uint)s * 2246822519u;
            h = (h ^ (h >> 13)) * 1274126177u;
            return h ^ (h >> 16);
        }
    }

    public static float H01(int x, int y, int s)
    {
        return (Hash(x, y, s) & 0xFFFFFFu) / 16777216f;
    }

    static int Wrap(int v, int per)
    {
        int m = v % per;
        return m < 0 ? m + per : m;
    }

    static float G(int cx, int cy, float dx, float dy, int per, int seed)
    {
        float a = H01(Wrap(cx, per), Wrap(cy, per), seed) * 6.2831853f;
        return Mathf.Cos(a) * dx + Mathf.Sin(a) * dy;
    }

    public static float Gn(float u, float v, int per, int seed)
    {
        float X = u * per, Y = v * per;
        int ix = Mathf.FloorToInt(X), iy = Mathf.FloorToInt(Y);
        float fx = X - ix, fy = Y - iy;
        float n00 = G(ix, iy, fx, fy, per, seed);
        float n10 = G(ix + 1, iy, fx - 1f, fy, per, seed);
        float n01 = G(ix, iy + 1, fx, fy - 1f, per, seed);
        float n11 = G(ix + 1, iy + 1, fx - 1f, fy - 1f, per, seed);
        float ux = fx * fx * fx * (fx * (fx * 6f - 15f) + 10f);
        float uy = fy * fy * fy * (fy * (fy * 6f - 15f) + 10f);
        float r = (n00 * (1f - ux) + n10 * ux) * (1f - uy) + (n01 * (1f - ux) + n11 * ux) * uy;
        return Mathf.Clamp01(r * 0.7071f + 0.5f);
    }

    public static float Fbm(float u, float v, int per, int octs, int seed)
    {
        float t = 0f, a = 1f, tot = 0f;
        int p = per;
        for (int k = 0; k < octs; k++)
        {
            t += Gn(u, v, p, seed + k * 7) * a;
            tot += a; a *= 0.5f; p *= 2;
        }
        return t / tot;
    }

    public static void Worley(float u, float v, int per, int seed, out float f1, out float f2, out float id)
    {
        float X = u * per, Y = v * per;
        int ix = Mathf.FloorToInt(X), iy = Mathf.FloorToInt(Y);
        f1 = 9f; f2 = 9f; id = 0f;
        for (int dy = -1; dy <= 1; dy++)
            for (int dx = -1; dx <= 1; dx++)
            {
                int cx = ix + dx, cy = iy + dy;
                int wx = Wrap(cx, per), wy = Wrap(cy, per);
                float px = cx + H01(wx, wy, seed), py = cy + H01(wx, wy, seed + 1);
                float d = Mathf.Sqrt((px - X) * (px - X) + (py - Y) * (py - Y));
                if (d < f1) { f2 = f1; f1 = d; id = H01(wx, wy, seed + 2); }
                else if (d < f2) f2 = d;
            }
    }

    public static float Smooth(float a, float b, float x)
    {
        float t = Mathf.Clamp01((x - a) / (b - a));
        return t * t * (3f - 2f * t);
    }

    public static float World(float x, float z, float feature, int seed)
    {
        int per = Mathf.Max(2, Mathf.RoundToInt(512f / feature));
        float u = Mathf.Repeat((x + 256f) / 512f, 1f), v = Mathf.Repeat((z + 256f) / 512f, 1f);
        return Gn(u, v, per, seed);
    }

    public static float WorldF(float x, float z, float feature, int octs, int seed)
    {
        int per = Mathf.Max(2, Mathf.RoundToInt(512f / feature));
        float u = Mathf.Repeat((x + 256f) / 512f, 1f), v = Mathf.Repeat((z + 256f) / 512f, 1f);
        return Fbm(u, v, per, octs, seed);
    }
}

public sealed class TexCanvas
{
    public readonly int S;
    public readonly float[] r, g, b, h, a;
    public TexCanvas(int size)
    {
        S = size;
        int n = size * size;
        r = new float[n]; g = new float[n]; b = new float[n]; h = new float[n]; a = new float[n];
    }

    public void Fill(int i, float cr, float cg, float cb, float hh) { r[i] = cr; g[i] = cg; b[i] = cb; h[i] = hh; }

    int Idx(int px, int py)
    {
        int ix = px % S; if (ix < 0) ix += S;
        int iy = py % S; if (iy < 0) iy += S;
        return iy * S + ix;
    }

    public void Stamp(float x, float y, float rad, float cr, float cg, float cb, float z)
    {
        int x0 = Mathf.FloorToInt(x - rad - 1f), x1 = Mathf.CeilToInt(x + rad + 1f);
        int y0 = Mathf.FloorToInt(y - rad - 1f), y1 = Mathf.CeilToInt(y + rad + 1f);
        for (int py = y0; py <= y1; py++)
            for (int px = x0; px <= x1; px++)
            {
                float dx = px + 0.5f - x, dy = py + 0.5f - y;
                float al = Mathf.Clamp01(rad + 0.5f - Mathf.Sqrt(dx * dx + dy * dy));
                if (al <= 0f) continue;
                int i = Idx(px, py);
                if (z < h[i] - 0.02f) continue;
                r[i] = r[i] * (1f - al) + cr * al;
                g[i] = g[i] * (1f - al) + cg * al;
                b[i] = b[i] * (1f - al) + cb * al;
                if (al > 0.4f && z > h[i]) h[i] = z;
                if (al > a[i]) a[i] = al;
            }
    }

    public void Blade(float x, float y, float ang, float ln, float wd, float curve,
        float r0, float g0, float b0, float r1, float g1, float b1, float z0, float z1)
    {
        int n = Mathf.Max(3, (int)(ln / 0.8f));
        float c0 = Mathf.Cos(ang), s0 = Mathf.Sin(ang), c1 = Mathf.Cos(ang + curve), s1 = Mathf.Sin(ang + curve);
        for (int k = 0; k <= n; k++)
        {
            float t = k / (float)n;
            float px = x + c0 * ln * t * 0.7f + c1 * ln * t * t * 0.3f;
            float py = y + s0 * ln * t * 0.7f + s1 * ln * t * t * 0.3f;
            float rad = Mathf.Max(0.55f, wd * 0.5f * (1f - t * 0.85f));
            Stamp(px, py, rad, r0 + (r1 - r0) * t, g0 + (g1 - g0) * t, b0 + (b1 - b0) * t, z0 + (z1 - z0) * t);
        }
    }

    public void Leaf(float x, float y, float ang, float ln, float wd, float cr, float cg, float cb, float vr, float vg, float vb, float z)
    {
        float ca = Mathf.Cos(ang), sa = Mathf.Sin(ang);
        float R = ln * 0.6f + wd;
        int x0 = Mathf.FloorToInt(x - R), x1 = Mathf.CeilToInt(x + R), y0 = Mathf.FloorToInt(y - R), y1 = Mathf.CeilToInt(y + R);
        for (int py = y0; py <= y1; py++)
            for (int px = x0; px <= x1; px++)
            {
                float dx = px + 0.5f - x, dy = py + 0.5f - y;
                float t = (dx * ca + dy * sa) / ln + 0.5f;
                if (t <= 0f || t >= 1f) continue;
                float s = -dx * sa + dy * ca;
                float prof = wd * 0.5f * Mathf.Pow(Mathf.Clamp01(Mathf.Sin(t * Mathf.PI)), 0.75f);
                float aS = Mathf.Abs(s);
                if (aS >= prof) continue;
                float edge = Mathf.Clamp01(prof - aS);
                float dome = z + 0.06f * (1f - aS / Mathf.Max(prof, 0.001f));
                int i = Idx(px, py);
                if (dome < h[i] - 0.03f) continue;
                float mid = Mathf.Clamp01(1f - aS / 0.9f) * 0.5f;
                float lr = cr * (1f - mid) + vr * mid, lg = cg * (1f - mid) + vg * mid, lb = cb * (1f - mid) + vb * mid;
                r[i] = r[i] * (1f - edge) + lr * edge;
                g[i] = g[i] * (1f - edge) + lg * edge;
                b[i] = b[i] * (1f - edge) + lb * edge;
                h[i] = dome;
                if (edge > a[i]) a[i] = edge;
            }
    }

    public void Ellipse(float x, float y, float rx, float ry, float ang, float cr, float cg, float cb, float z0, float dome, float spk)
    {
        float R = Mathf.Max(rx, ry) + 1.5f;
        float ca = Mathf.Cos(ang), sa = Mathf.Sin(ang);
        int x0 = Mathf.FloorToInt(x - R), x1 = Mathf.CeilToInt(x + R), y0 = Mathf.FloorToInt(y - R), y1 = Mathf.CeilToInt(y + R);
        float mr = Mathf.Min(rx, ry);
        for (int py = y0; py <= y1; py++)
            for (int px = x0; px <= x1; px++)
            {
                float dx = px + 0.5f - x, dy = py + 0.5f - y;
                float lx = (dx * ca + dy * sa) / rx, ly = (-dx * sa + dy * ca) / ry;
                float r2 = lx * lx + ly * ly;
                if (r2 >= 1f) continue;
                float edge = Mathf.Clamp01((1f - Mathf.Sqrt(r2)) * mr * 1.2f);
                float dm = Mathf.Sqrt(Mathf.Clamp01(1f - r2));
                float hz = z0 + dome * dm;
                int i = Idx(px, py);
                if (hz < h[i] - 0.01f) continue;
                float shade = 0.62f + 0.55f * Mathf.Clamp01(0.5f + 0.5f * (-lx * 0.5f - ly * 0.6f) * (1f - dm * 0.5f)) * (0.4f + 0.6f * dm);
                float sp = 1f + spk * (TNoise.H01(px, py, 3) - 0.5f);
                float k = shade * sp;
                r[i] = r[i] * (1f - edge) + cr * k * edge;
                g[i] = g[i] * (1f - edge) + cg * k * edge;
                b[i] = b[i] * (1f - edge) + cb * k * edge;
                if (edge > 0.3f) h[i] = hz;
                if (edge > a[i]) a[i] = edge;
            }
    }
}
