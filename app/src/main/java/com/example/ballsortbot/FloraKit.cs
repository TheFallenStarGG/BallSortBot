using System.Collections.Generic;
using UnityEngine;
using UnityEngine.Rendering;

public sealed class Mb
{
    public readonly List<Vector3> V = new List<Vector3>();
    public readonly List<Vector3> N = new List<Vector3>();
    public readonly List<Vector2> UV = new List<Vector2>();
    public readonly List<Vector2> UV2 = new List<Vector2>();
    public readonly List<Color32> C = new List<Color32>();
    public readonly List<int> T0 = new List<int>();
    public readonly List<int> T1 = new List<int>();

    public int Vert(Vector3 p, Vector3 n, Vector2 uv, Color32 c, float baseY)
    {
        V.Add(p); N.Add(n); UV.Add(uv); UV2.Add(new Vector2(baseY, 0f)); C.Add(c);
        return V.Count - 1;
    }

    public void Tri(int sub, int a, int b, int c)
    {
        var t = sub == 0 ? T0 : T1;
        t.Add(a); t.Add(b); t.Add(c);
    }

    public Mesh ToMesh(string name)
    {
        var m = new Mesh { name = name };
        if (V.Count > 65000) m.indexFormat = IndexFormat.UInt32;
        m.SetVertices(V); m.SetNormals(N); m.SetUVs(0, UV); m.SetUVs(1, UV2); m.SetColors(C);
        m.subMeshCount = 2;
        m.SetTriangles(T0, 0);
        m.SetTriangles(T1, 1);
        m.RecalculateBounds();
        return m;
    }

    public void Card(Vector3 basePos, Vector3 right, Vector3 up, float w, float h, Vector4 rect, Color32 col, Vector3 normal, float flexBase, float flexTop, int sub, int rows, float bend, Vector3 fwd)
    {
        int b = V.Count;
        for (int r = 0; r <= rows; r++)
        {
            float t = r / (float)rows;
            float flex = Mathf.Lerp(flexBase, flexTop, t);
            Color32 c = new Color32(col.r, col.g, col.b, (byte)(Mathf.Clamp01(flex) * 255f));
            Vector3 center = basePos + up * (h * t) + fwd * (bend * t * t);
            for (int s = 0; s < 2; s++)
            {
                float side = s == 0 ? -0.5f : 0.5f;
                Vector3 p = center + right * (w * side * (1f - 0.12f * t * t));
                Vector2 uv = new Vector2(rect.x + rect.z * (s == 0 ? 0f : 1f), rect.y + rect.w * t);
                Vert(p, normal, uv, c, basePos.y);
            }
        }
        for (int r = 0; r < rows; r++)
        {
            int i0 = b + r * 2, i1 = i0 + 1, i2 = i0 + 2, i3 = i0 + 3;
            Tri(sub, i0, i2, i1);
            Tri(sub, i1, i2, i3);
        }
    }
}

public static class FloraKit
{
    public sealed class Br
    {
        public readonly List<Vector3> p = new List<Vector3>();
        public readonly List<float> r = new List<float>();
        public int depth;
        public bool root;
    }

    public struct LeafPt { public Vector3 pos, dir; public int depth; public float t; }

    sealed class Sp
    {
        public int kind;
        public int maxDepth = 3;
        public float[] seg = { 0.42f, 0.30f, 0.2f, 0.13f };
        public float[] curl = { 0.10f, 0.18f, 0.25f, 0.3f };
        public float[] tropA = { 0.02f, 0.05f, 0.04f, 0.03f };
        public float[] tropB = { 0.02f, 0.02f, 0.0f, -0.02f };
        public float[] count = { 7f, 3f, 3f, 0f };
        public float[] angMin = { 40f, 35f, 35f, 30f };
        public float[] angMax = { 75f, 70f, 70f, 60f };
        public float[] lenRatio = { 0.5f, 0.55f, 0.55f, 0.5f };
        public float[] radRatio = { 0.5f, 0.6f, 0.6f, 0.6f };
        public float startT = 0.35f;
        public float taper = 0.9f;
        public float tipFork;
        public float twist;
        public float flare = 0.6f;
        public int lobes = 5;
        public int bark;
        public int leafTile = -1;
        public float leafSize = 0.8f;
        public float leafChance = 0.5f;
        public int leafMinDepth = 2;
        public Color leafCol = Color.white;
        public Vector3 wind = Vector3.zero;
        public float windAmt;
    }

    static Sp Species(int kind, float h)
    {
        var s = new Sp { kind = kind };
        switch (kind)
        {
            case 0:
                s.bark = 0; s.leafTile = FloraTex.TLeaf; s.leafSize = 0.9f; s.leafChance = 0.35f; s.leafMinDepth = 2;
                s.tipFork = 2f; s.twist = 0.35f; s.flare = 0.9f; s.lobes = 6;
                s.leafCol = new Color(0.8f, 0.72f, 0.6f);
                break;
            case 1:
                s.bark = 2; s.leafTile = FloraTex.TPine; s.leafSize = 1.5f; s.leafChance = 0.9f; s.leafMinDepth = 1; s.maxDepth = 2;
                s.seg = new[] { 0.5f, 0.3f, 0.2f, 0.12f };
                s.curl = new[] { 0.05f, 0.1f, 0.2f, 0.3f };
                s.count = new[] { 16f, 3f, 0f, 0f };
                s.angMin = new[] { 68f, 40f, 30f, 30f }; s.angMax = new[] { 98f, 70f, 60f, 60f };
                s.lenRatio = new[] { 0.3f, 0.5f, 0.5f, 0.5f };
                s.radRatio = new[] { 0.3f, 0.5f, 0.5f, 0.5f };
                s.tropA = new[] { 0f, -0.05f, 0f, 0f }; s.tropB = new[] { 0f, -0.25f, -0.1f, 0f };
                s.startT = 0.28f; s.taper = 0.8f; s.twist = 0.05f; s.flare = 0.5f; s.lobes = 4;
                s.leafCol = new Color(0.85f, 0.9f, 0.85f);
                s.windAmt = 0.9f; s.wind = new Vector3(-0.8f, 0f, 0.3f).normalized;
                break;
            case 2:
                s.bark = 1; s.leafTile = FloraTex.TBirch; s.leafSize = 0.55f; s.leafChance = 0.6f; s.leafMinDepth = 2;
                s.seg = new[] { 0.4f, 0.26f, 0.18f, 0.12f };
                s.count = new[] { 8f, 4f, 3f, 0f };
                s.angMin = new[] { 22f, 25f, 30f, 30f }; s.angMax = new[] { 48f, 55f, 60f, 60f };
                s.lenRatio = new[] { 0.45f, 0.5f, 0.5f, 0.5f };
                s.tropA = new[] { 0.03f, 0.06f, 0.0f, 0f }; s.tropB = new[] { 0.01f, -0.18f, -0.25f, -0.1f };
                s.curl = new[] { 0.07f, 0.14f, 0.2f, 0.25f };
                s.flare = 0.3f; s.twist = 0.1f; s.startT = 0.3f;
                s.leafCol = new Color(0.9f, 0.9f, 0.7f);
                break;
            case 3:
                s.bark = 0; s.leafTile = -1; s.tipFork = 1f; s.twist = 0.45f; s.flare = 1.0f; s.lobes = 5;
                s.lenRatio = new[] { 0.42f, 0.5f, 0.5f, 0.5f };
                s.count = new[] { 5f, 3f, 2f, 0f };
                break;
            case 4:
                s.bark = 0; s.leafTile = FloraTex.TBramble; s.leafSize = 0.55f; s.leafChance = 0.45f; s.leafMinDepth = 1; s.maxDepth = 2;
                s.seg = new[] { 0.22f, 0.16f, 0.12f, 0.1f };
                s.curl = new[] { 0.12f, 0.2f, 0.25f, 0.3f };
                s.tropA = new[] { 0.35f, 0.1f, 0f, 0f }; s.tropB = new[] { -0.55f, -0.2f, -0.1f, 0f };
                s.count = new[] { 3f, 2f, 0f, 0f };
                s.angMin = new[] { 50f, 40f, 30f, 30f }; s.angMax = new[] { 85f, 70f, 60f, 60f };
                s.lenRatio = new[] { 0.5f, 0.5f, 0.5f, 0.5f };
                s.radRatio = new[] { 0.5f, 0.5f, 0.5f, 0.5f };
                s.startT = 0.25f; s.flare = 0f; s.taper = 0.7f;
                s.leafCol = new Color(0.75f, 0.85f, 0.7f);
                break;
            default:
                s.bark = 0; s.leafTile = FloraTex.TGorse; s.leafSize = 0.8f; s.leafChance = 0.5f; s.leafMinDepth = 1; s.maxDepth = 2;
                s.seg = new[] { 0.2f, 0.14f, 0.1f, 0.1f };
                s.curl = new[] { 0.2f, 0.3f, 0.3f, 0.3f };
                s.tropA = new[] { 0.12f, 0.05f, 0f, 0f }; s.tropB = new[] { 0.04f, 0f, 0f, 0f };
                s.count = new[] { 4f, 3f, 0f, 0f };
                s.angMin = new[] { 35f, 35f, 30f, 30f }; s.angMax = new[] { 75f, 70f, 60f, 60f };
                s.lenRatio = new[] { 0.55f, 0.5f, 0.5f, 0.5f };
                s.startT = 0.2f; s.flare = 0f; s.taper = 0.7f;
                s.leafCol = new Color(0.8f, 0.9f, 0.7f);
                break;
        }
        return s;
    }

    static float Rf(System.Random r) { return (float)r.NextDouble(); }

    static Vector3 Perp(System.Random R, Vector3 dir)
    {
        Vector3 a = Mathf.Abs(dir.y) < 0.9f ? Vector3.up : Vector3.right;
        Vector3 u = Vector3.Cross(dir, a).normalized;
        Vector3 v = Vector3.Cross(dir, u);
        float t = Rf(R) * 6.2831853f;
        return u * Mathf.Cos(t) + v * Mathf.Sin(t);
    }

    static void Grow(System.Random R, List<Br> list, List<LeafPt> leaves, Vector3 pos, Vector3 dir, float len, float r0, int depth, Sp sp, bool root)
    {
        var b = new Br { depth = depth, root = root };
        list.Add(b);
        float seg = sp.seg[Mathf.Min(depth, 3)];
        int n = Mathf.Max(3, Mathf.CeilToInt(len / seg));
        float step = len / n;
        float rTip = Mathf.Max(0.006f, r0 * 0.08f);
        b.p.Add(pos); b.r.Add(r0);
        int d = Mathf.Min(depth, 3);
        float curl = sp.curl[d];
        for (int i = 1; i <= n; i++)
        {
            float t = i / (float)n;
            float trop = Mathf.Lerp(sp.tropA[d], sp.tropB[d], Mathf.SmoothStep(0.15f, 0.85f, t));
            if (root) trop = -0.12f;
            dir = (dir + Perp(R, dir) * curl * Rf(R) + Vector3.up * trop).normalized;
            if (depth == 0 && sp.twist > 0f)
            {
                float ta = (Rf(R) - 0.5f) * sp.twist;
                dir = (Quaternion.AngleAxis(ta * 57.3f, Vector3.up) * dir);
                dir.y = Mathf.Max(dir.y, 0.55f);
                dir.Normalize();
            }
            if (sp.windAmt > 0f && depth <= 1) dir = (dir + sp.wind * sp.windAmt * 0.06f * t).normalized;
            pos += dir * step;
            if (root && pos.y < -0.12f) { pos.y = -0.12f; dir.y = Mathf.Max(dir.y, 0f); }
            b.p.Add(pos);
            b.r.Add(Mathf.Lerp(r0, rTip, Mathf.Pow(t, sp.taper)));
            if (depth >= sp.leafMinDepth && t > 0.25f && sp.leafTile >= 0 && Rf(R) < sp.leafChance)
                leaves.Add(new LeafPt { pos = pos, dir = dir, depth = depth, t = t });
        }
        if (depth >= sp.maxDepth) return;
        float cnt = sp.count[d];
        int nc = Mathf.RoundToInt(cnt * (0.75f + 0.5f * Rf(R)));
        float golden = Rf(R) * 6.28f;
        for (int c = 0; c < nc; c++)
        {
            float tc = Mathf.Lerp(sp.startT, 0.98f, (c + Rf(R) * 0.8f) / Mathf.Max(1, nc));
            int idx = Mathf.Clamp(Mathf.RoundToInt(tc * n), 1, n);
            Vector3 cp = b.p[idx];
            Vector3 pd = (b.p[Mathf.Min(idx + 1, n)] - b.p[idx - 1]).normalized;
            float ang = Mathf.Lerp(sp.angMin[d], sp.angMax[d], Rf(R));
            golden += 2.399f;
            Vector3 side = Vector3.Cross(pd, Mathf.Abs(pd.y) < 0.9f ? Vector3.up : Vector3.right).normalized;
            side = Quaternion.AngleAxis(golden * 57.3f, pd) * side;
            Vector3 cd = Quaternion.AngleAxis(ang, Vector3.Cross(pd, side)) * pd;
            cd = (cd * 0.8f + side * 0.2f).normalized;
            if (sp.windAmt > 0f)
            {
                float side2 = Vector3.Dot(new Vector3(cd.x, 0f, cd.z).normalized, sp.wind);
                cd = (cd + sp.wind * 0.18f * sp.windAmt).normalized;
                tc = Mathf.Min(tc, 0.99f);
                float cl = len * sp.lenRatio[d] * (1.15f - tc * 0.9f) * (1f + 0.55f * side2 * sp.windAmt);
                Grow(R, list, leaves, cp, cd, Mathf.Max(0.25f, cl), Mathf.Min(b.r[idx] * sp.radRatio[d], b.r[idx] * 0.8f), depth + 1, sp, false);
            }
            else
            {
                float cl = len * sp.lenRatio[d] * (1.2f - tc * 0.7f);
                Grow(R, list, leaves, cp, cd, Mathf.Max(0.2f, cl), Mathf.Min(b.r[idx] * sp.radRatio[d], b.r[idx] * 0.85f), depth + 1, sp, false);
            }
        }
        if (sp.tipFork > 0.5f && depth <= 1)
        {
            int nf = depth == 0 ? Mathf.RoundToInt(sp.tipFork) + 1 : 2;
            for (int f = 0; f < nf; f++)
            {
                Vector3 side = Perp(R, dir);
                Vector3 fd = (dir + side * (0.55f + 0.35f * Rf(R))).normalized;
                Grow(R, list, leaves, pos, fd, len * (depth == 0 ? 0.42f : 0.5f) * (0.8f + 0.4f * Rf(R)), b.r[b.r.Count - 1] * 3.2f + 0.02f, depth + 1, sp, false);
            }
        }
    }

    static void Sweep(Mb mb, Br b, int radial, float flexScale, Color32 tint, Sp sp, float baseY)
    {
        int n = b.p.Count;
        if (n < 2) return;
        Vector3 T0 = (b.p[1] - b.p[0]).normalized;
        Vector3 nrm = Vector3.Cross(T0, Mathf.Abs(T0.y) < 0.9f ? Vector3.up : Vector3.right).normalized;
        float r0 = b.r[0];
        float uTiles = Mathf.Max(1f, Mathf.Round(6.2832f * r0 / 0.55f));
        float vScale = 1f / 0.55f;
        float vAcc = 0f;
        int first = mbCount(mb);
        Vector3 Tprev = T0;
        float phase = (b.p[0].x * 3.7f + b.p[0].z * 1.9f);
        for (int i = 0; i < n; i++)
        {
            Vector3 T = i == 0 ? T0 : (i == n - 1 ? (b.p[i] - b.p[i - 1]).normalized : (b.p[i + 1] - b.p[i - 1]).normalized);
            if (i > 0)
            {
                Vector3 bn = Vector3.Cross(Tprev, T);
                if (bn.sqrMagnitude > 1e-9f)
                {
                    float ang = Mathf.Asin(Mathf.Clamp(bn.magnitude, 0f, 1f)) * Mathf.Rad2Deg;
                    nrm = Quaternion.AngleAxis(ang, bn.normalized) * nrm;
                }
                vAcc += (b.p[i] - b.p[i - 1]).magnitude;
            }
            Tprev = T;
            Vector3 bin = Vector3.Cross(T, nrm);
            float rad = b.r[i];
            float h = b.p[i].y - baseY;
            float t01 = i / (float)(n - 1);
            float flex = b.depth == 0 ? Mathf.Clamp01(h * 0.05f) * 0.12f : Mathf.Clamp01(0.25f + 0.75f * t01) * flexScale;
            float ao = b.depth == 0 ? Mathf.Lerp(0.55f, 1f, Mathf.Clamp01(h * 0.6f)) : Mathf.Lerp(0.75f, 1f, t01);
            Color32 c = new Color32((byte)(tint.r * ao), (byte)(tint.g * ao), (byte)(tint.b * ao), (byte)(Mathf.Clamp01(flex) * 255f));
            for (int j = 0; j <= radial; j++)
            {
                float th = j / (float)radial * 6.2831853f;
                float lobe = 1f;
                if (b.depth == 0 && sp.flare > 0f)
                    lobe = 1f + sp.flare * Mathf.Exp(-Mathf.Max(h, 0f) * 2.4f) * (0.3f + 0.7f * Mathf.Max(0f, Mathf.Cos(sp.lobes * th + phase)));
                else if (b.root) lobe = 1f;
                Vector3 dv = nrm * Mathf.Cos(th) + bin * Mathf.Sin(th);
                float wob = 1f + 0.06f * Mathf.Sin(th * 3f + b.p[i].y * 2.3f + phase);
                mb.Vert(b.p[i] + dv * (rad * lobe * wob), dv, new Vector2(j / (float)radial * uTiles, vAcc * vScale), c, baseY);
            }
        }
        int rv = radial + 1;
        for (int i = 0; i < n - 1; i++)
            for (int j = 0; j < radial; j++)
            {
                int a = first + i * rv + j, b2 = a + 1, c2 = a + rv, d2 = c2 + 1;
                mb.Tri(0, a, b2, c2);
                mb.Tri(0, b2, d2, c2);
            }
    }

    static int mbCount(Mb mb) { return mb.V.Count; }

    public static Mesh Tree(int kind, int seed, float h, int lod, bool leavesOn)
    {
        var sp = Species(kind, h);
        var R = new System.Random(seed * 7919 + kind * 131 + 17);
        var list = new List<Br>();
        var leaves = new List<LeafPt>();
        float r0 = kind == 2 ? 0.045f + 0.02f * h : (kind == 1 ? 0.07f + 0.035f * h : 0.09f + 0.045f * h);
        float len0 = h * (kind == 1 ? 0.95f : kind == 2 ? 0.7f : 0.6f);
        Vector3 d0 = Vector3.up;
        if (kind == 1) d0 = (Vector3.up + sp.wind * 0.18f).normalized;
        else d0 = (Vector3.up + new Vector3((Rf(R) - 0.5f) * 0.2f, 0f, (Rf(R) - 0.5f) * 0.2f)).normalized;
        Grow(R, list, leaves, new Vector3(0f, -0.25f, 0f), d0, len0 + 0.25f, r0, 0, sp, false);
        int nroots = kind == 2 ? 3 : 5;
        if (kind <= 3)
            for (int i = 0; i < nroots; i++)
            {
                float a = i / (float)nroots * 6.2832f + Rf(R) * 0.8f;
                Vector3 rd = new Vector3(Mathf.Cos(a), 0.05f, Mathf.Sin(a)).normalized;
                Grow(R, list, leaves, new Vector3(0f, 0.1f, 0f) + rd * r0 * 0.8f, rd, 0.9f + Rf(R) * 1.3f, r0 * 0.5f, 3, sp, true);
            }
        return BuildSkeleton(list, leaves, sp, lod, leavesOn, h, R);
    }

    public static Mesh Shrub(int kind, int seed, float h, int lod)
    {
        var sp = Species(kind, h);
        var R = new System.Random(seed * 6151 + kind * 71 + 3);
        var list = new List<Br>();
        var leaves = new List<LeafPt>();
        int stems = kind == 4 ? 5 : 7;
        for (int i = 0; i < stems; i++)
        {
            float a = i / (float)stems * 6.2832f + Rf(R) * 0.6f;
            float up = kind == 4 ? 0.9f + 0.8f * Rf(R) : 1.6f + 0.6f * Rf(R);
            Vector3 d = new Vector3(Mathf.Cos(a) * 0.45f, up, Mathf.Sin(a) * 0.45f).normalized;
            Grow(R, list, leaves, new Vector3(Mathf.Cos(a) * 0.08f, -0.05f, Mathf.Sin(a) * 0.08f), d, h * (kind == 4 ? 1.7f : 0.95f) * (0.75f + 0.5f * Rf(R)), kind == 4 ? 0.022f : 0.03f, 0, sp, false);
        }
        return BuildSkeleton(list, leaves, sp, lod, true, h, R);
    }

    static Mesh BuildSkeleton(List<Br> list, List<LeafPt> leaves, Sp sp, int lod, bool leavesOn, float h, System.Random R)
    {
        var mb = new Mb();
        int maxD = lod == 0 ? 9 : (lod == 1 ? 2 : 1);
        int[] radial = lod == 0 ? new[] { 12, 8, 6, 5 } : (lod == 1 ? new[] { 8, 6, 4, 4 } : new[] { 6, 4, 3, 3 });
        Color32 tint = sp.kind == 2 ? new Color32(255, 255, 255, 255) : new Color32(255, 255, 255, 255);
        for (int i = 0; i < list.Count; i++)
        {
            var b = list[i];
            if (b.depth > maxD && !(b.root && lod < 2)) continue;
            if (b.root && lod == 2) continue;
            Sweep(mb, b, radial[Mathf.Min(b.depth, 3)], 1f, tint, sp, 0f);
        }
        if (leavesOn && sp.leafTile >= 0)
        {
            Vector4 rect = FloraTex.TileRect(sp.leafTile);
            int stride = lod == 0 ? 1 : (lod == 1 ? 2 : 4);
            float scale = lod == 0 ? 1f : (lod == 1 ? 1.35f : 2.1f);
            Vector3 crown = new Vector3(0f, h * 0.72f, 0f);
            for (int i = 0; i < leaves.Count; i += stride)
            {
                var lp = leaves[i];
                float s = sp.leafSize * scale * (0.7f + 0.6f * Rf(R));
                float k = 0.75f + 0.4f * Rf(R);
                Color32 col = new Color32((byte)Mathf.Clamp(sp.leafCol.r * k * 255f, 0, 255), (byte)Mathf.Clamp(sp.leafCol.g * k * 255f, 0, 255), (byte)Mathf.Clamp(sp.leafCol.b * k * 255f, 0, 255), 255);
                Vector3 up = (lp.dir * 0.6f + Vector3.up * 0.4f).normalized;
                Vector3 right = Perp(R, up);
                Vector3 outN = (lp.pos - crown).normalized;
                Vector3 nrm = (outN * 0.6f + Vector3.up * 0.4f).normalized;
                Vector3 baseP = lp.pos - up * (s * 0.18f);
                mb.Card(baseP, right, up, s * 0.9f, s, rect, col, nrm, 0.5f, 1f, 1, 2, 0f, Vector3.zero);
                if (lod == 0)
                {
                    Vector3 right2 = Vector3.Cross(up, right).normalized;
                    mb.Card(baseP, right2, up, s * 0.9f, s, rect, col, nrm, 0.5f, 1f, 1, 2, 0f, Vector3.zero);
                }
            }
        }
        return mb.ToMesh("Tree");
    }

    public static Mesh Log(int seed, float len, float rad, bool stump)
    {
        var R = new System.Random(seed * 977 + 5);
        var sp = Species(3, 3f);
        sp.flare = stump ? 0.8f : 0f;
        var b = new Br { depth = 0 };
        int n = stump ? 4 : Mathf.Max(4, Mathf.RoundToInt(len / 0.4f));
        Vector3 bend = new Vector3((Rf(R) - 0.5f) * 0.3f, 0f, (Rf(R) - 0.5f) * 0.3f);
        for (int i = 0; i <= n; i++)
        {
            float t = i / (float)n;
            Vector3 p = stump ? new Vector3(0f, -0.2f + t * len, 0f) : new Vector3(0f, 0f, t * len);
            p += bend * t * t * len * 0.3f;
            b.p.Add(p);
            b.r.Add(rad * (1f - 0.12f * t) * (1f + 0.04f * Mathf.Sin(i * 2.1f)));
        }
        var mb = new Mb();
        Sweep(mb, b, 12, 0f, new Color32(255, 255, 255, 255), sp, -0.2f);
        Vector3 pe = b.p[b.p.Count - 1];
        Vector3 de = (b.p[b.p.Count - 1] - b.p[b.p.Count - 2]).normalized;
        Vector3 ax = Vector3.Cross(de, Vector3.up).sqrMagnitude < 0.01f ? Vector3.right : Vector3.Cross(de, Vector3.up).normalized;
        Vector3 ay = Vector3.Cross(de, ax);
        int ci = mb.Vert(pe, de, new Vector2(0.5f, 0.5f), new Color32(190, 165, 125, 0), -0.2f);
        int ring0 = mb.V.Count;
        float er = b.r[b.r.Count - 1];
        for (int j = 0; j <= 12; j++)
        {
            float th = j / 12f * 6.2832f;
            mb.Vert(pe + (ax * Mathf.Cos(th) + ay * Mathf.Sin(th)) * er, de, new Vector2(0.5f + 0.5f * Mathf.Cos(th), 0.5f + 0.5f * Mathf.Sin(th)), new Color32(150, 125, 95, 0), -0.2f);
        }
        for (int j = 0; j < 12; j++) mb.Tri(0, ci, ring0 + j, ring0 + j + 1);
        return mb.ToMesh(stump ? "Stump" : "Log");
    }

    public static Mesh Mushroom(int seed)
    {
        var R = new System.Random(seed * 31 + 9);
        var mb = new Mb();
        int rad = 10;
        float[] pr = { 0.35f, 0.3f, 0.26f, 0.24f, 0.4f, 0.85f, 1.0f, 0.82f, 0.45f, 0.0f };
        float[] py = { 0f, 0.35f, 0.7f, 1.0f, 1.04f, 1.25f, 1.5f, 1.72f, 1.82f, 1.86f };
        float sc = 0.05f + 0.05f * Rf(R);
        int first = 0;
        for (int i = 0; i < pr.Length; i++)
        {
            bool cap = i >= 4;
            Color32 c = cap ? new Color32(190, 175, 150, 0) : new Color32(215, 205, 190, 0);
            if (cap && i >= 6) c = new Color32(150, 120, 95, 0);
            for (int j = 0; j <= rad; j++)
            {
                float th = j / (float)rad * 6.2832f;
                Vector3 dv = new Vector3(Mathf.Cos(th), cap ? 0.5f : 0f, Mathf.Sin(th)).normalized;
                mb.Vert(new Vector3(Mathf.Cos(th) * pr[i] * sc, py[i] * sc, Mathf.Sin(th) * pr[i] * sc), dv, new Vector2(j / (float)rad, i / 9f), c, 0f);
            }
        }
        for (int i = 0; i < pr.Length - 1; i++)
            for (int j = 0; j < rad; j++)
            {
                int a = first + i * (rad + 1) + j, b2 = a + 1, c2 = a + rad + 1, d2 = c2 + 1;
                mb.Tri(0, a, c2, b2);
                mb.Tri(0, b2, c2, d2);
            }
        return mb.ToMesh("Mushroom");
    }

    static int Mid(Dictionary<long, int> cache, List<Vector3> v, int a, int b)
    {
        long key = a < b ? ((long)a << 32) | (uint)b : ((long)b << 32) | (uint)a;
        int idx;
        if (cache.TryGetValue(key, out idx)) return idx;
        v.Add(((v[a] + v[b]) * 0.5f).normalized);
        idx = v.Count - 1;
        cache[key] = idx;
        return idx;
    }

    static void Ico(int subdiv, out List<Vector3> v, out List<int> t)
    {
        float p = (1f + Mathf.Sqrt(5f)) * 0.5f;
        v = new List<Vector3>
        {
            new Vector3(-1, p, 0).normalized, new Vector3(1, p, 0).normalized, new Vector3(-1, -p, 0).normalized, new Vector3(1, -p, 0).normalized,
            new Vector3(0, -1, p).normalized, new Vector3(0, 1, p).normalized, new Vector3(0, -1, -p).normalized, new Vector3(0, 1, -p).normalized,
            new Vector3(p, 0, -1).normalized, new Vector3(p, 0, 1).normalized, new Vector3(-p, 0, -1).normalized, new Vector3(-p, 0, 1).normalized
        };
        t = new List<int> { 0, 11, 5, 0, 5, 1, 0, 1, 7, 0, 7, 10, 0, 10, 11, 1, 5, 9, 5, 11, 4, 11, 10, 2, 10, 7, 6, 7, 1, 8,
                            3, 9, 4, 3, 4, 2, 3, 2, 6, 3, 6, 8, 3, 8, 9, 4, 9, 5, 2, 4, 11, 6, 2, 10, 8, 6, 7, 9, 8, 1 };
        for (int s = 0; s < subdiv; s++)
        {
            var cache = new Dictionary<long, int>();
            var nt = new List<int>();
            for (int i = 0; i < t.Count; i += 3)
            {
                int a = t[i], b = t[i + 1], c = t[i + 2];
                int ab = Mid(cache, v, a, b), bc = Mid(cache, v, b, c), ca = Mid(cache, v, c, a);
                nt.Add(a); nt.Add(ab); nt.Add(ca);
                nt.Add(b); nt.Add(bc); nt.Add(ab);
                nt.Add(c); nt.Add(ca); nt.Add(bc);
                nt.Add(ab); nt.Add(bc); nt.Add(ca);
            }
            t = nt;
        }
    }

    static float RockR(Vector3 d, int seed, bool fine)
    {
        float ox = seed * 7.13f;
        float r = 0.78f + 0.34f * Mathf.PerlinNoise(d.x * 1.3f + ox, d.z * 1.3f + d.y * 1.1f + ox)
                        + 0.16f * Mathf.PerlinNoise(d.x * 2.9f + ox + 5f, d.z * 2.9f + d.y * 2.3f + ox);
        var R = new System.Random(seed * 53 + 7);
        for (int i = 0; i < 6; i++)
        {
            Vector3 n = new Vector3((float)R.NextDouble() - 0.5f, (float)R.NextDouble() - 0.4f, (float)R.NextDouble() - 0.5f).normalized;
            float o = 0.62f + 0.3f * (float)R.NextDouble();
            float dp = Vector3.Dot(d, n);
            if (dp > 0.05f) r = Mathf.Min(r, Mathf.Lerp(r, o / dp, 0.9f));
        }
        if (fine) r += 0.045f * (Mathf.PerlinNoise(d.x * 9f + ox, d.z * 9f + d.y * 7f) - 0.5f) + 0.02f * (Mathf.PerlinNoise(d.x * 21f + ox, d.z * 21f + d.y * 17f) - 0.5f);
        return r;
    }

    public static Mesh Rock(int seed, float flatten, int subdiv)
    {
        List<Vector3> v; List<int> t;
        Ico(subdiv, out v, out t);
        var pos = new Vector3[v.Count];
        for (int i = 0; i < v.Count; i++)
        {
            Vector3 d = v[i];
            float r = RockR(d, seed, subdiv >= 2);
            pos[i] = new Vector3(d.x * r, d.y * r * flatten, d.z * r);
        }
        var m = new Mesh { name = "Rock" };
        m.vertices = pos;
        m.triangles = t.ToArray();
        m.RecalculateNormals();
        var n = m.normals;
        var col = new Color32[pos.Length];
        var uv = new Vector2[pos.Length];
        for (int i = 0; i < pos.Length; i++)
        {
            float lich = Mathf.PerlinNoise(pos[i].x * 3.1f + seed, pos[i].z * 3.1f + pos[i].y * 2.7f);
            float ao = Mathf.Lerp(0.55f, 1f, Mathf.Clamp01((pos[i].y + 0.6f) * 0.9f));
            float moss = Mathf.Clamp01((n[i].y - 0.45f) * 2.2f) * Mathf.Clamp01((lich - 0.38f) * 3f);
            float k = 0.8f + 0.35f * Mathf.PerlinNoise(pos[i].x * 5f + seed * 3f, pos[i].z * 5f);
            float rr = Mathf.Lerp(k, 0.42f, moss * 0.6f) * ao, gg = Mathf.Lerp(k, 0.62f, moss * 0.6f) * ao, bb = Mathf.Lerp(k, 0.32f, moss * 0.6f) * ao;
            col[i] = new Color32((byte)(Mathf.Clamp01(rr) * 255f), (byte)(Mathf.Clamp01(gg) * 255f), (byte)(Mathf.Clamp01(bb) * 255f), 0);
            uv[i] = new Vector2(pos[i].x, pos[i].z);
        }
        m.colors32 = col;
        m.uv = uv;
        m.RecalculateBounds();
        return m;
    }

    public static Mesh RockHull(int seed, float flatten)
    {
        List<Vector3> v; List<int> t;
        Ico(1, out v, out t);
        var pos = new Vector3[v.Count];
        for (int i = 0; i < v.Count; i++)
        {
            Vector3 d = v[i];
            float r = RockR(d, seed, false) * 0.97f;
            pos[i] = new Vector3(d.x * r, d.y * r * flatten, d.z * r);
        }
        var m = new Mesh { name = "RockHull" };
        m.vertices = pos;
        m.triangles = t.ToArray();
        m.RecalculateBounds();
        return m;
    }
}
