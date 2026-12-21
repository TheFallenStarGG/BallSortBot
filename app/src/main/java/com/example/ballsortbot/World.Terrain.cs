using System.Collections;
using System.Collections.Generic;
using System.Threading.Tasks;
using UnityEngine;
using UnityEngine.Rendering;

public static partial class World
{
    const float TX0 = -168f, TZ0 = -28f, TSX = 336f, TSZ = 280f;
    const int TGX = 384, TGZ = 320, TCS = 32;
    const float TStep = 0.875f;
    const int SPX = 768, SPZ = 640;

    static float[] tH;
    static byte[] stAO, stLit;
    static TerrainTexData terrainTex;
    static Material terrainMat;
    static bool terrainRich;
    static readonly List<Mesh> terrainMeshes = new List<Mesh>();

    public static bool TerrainRich { get { return terrainRich; } }

    public static float TH(float x, float z)
    {
        float fx = (x - TX0) / TStep, fz = (z - TZ0) / TStep;
        if (fx < 0f) fx = 0f; else if (fx > TGX - 0.001f) fx = TGX - 0.001f;
        if (fz < 0f) fz = 0f; else if (fz > TGZ - 0.001f) fz = TGZ - 0.001f;
        int ix = (int)fx, iz = (int)fz;
        float tx = fx - ix, tz = fz - iz;
        int i0 = iz * (TGX + 1) + ix;
        float h00 = tH[i0], h10 = tH[i0 + 1], h01 = tH[i0 + TGX + 1], h11 = tH[i0 + TGX + 2];
        if (tx + tz <= 1f) return h00 + tx * (h10 - h00) + tz * (h01 - h00);
        return h11 + (1f - tx) * (h01 - h11) + (1f - tz) * (h10 - h11);
    }

    public static float GH(float x, float z)
    {
        return tH != null ? TH(x, z) : H(x, z);
    }

    public static float GSlope(float x, float z)
    {
        float hx = GH(x + 0.6f, z) - GH(x - 0.6f, z), hz = GH(x, z + 0.6f) - GH(x, z - 0.6f);
        float l = Mathf.Sqrt(hx * hx + hz * hz + 1.44f);
        return 1f - 1.2f / l;
    }

    static Color TerrainColor(float x, float z, float h, Vector3 n)
    {
        float noise = Mathf.PerlinNoise(x * 0.11f + 4f, z * 0.11f + 7f);
        float fine = Mathf.PerlinNoise(x * 0.9f, z * 0.9f);
        Color grassDark = new Color(0.10f, 0.15f, 0.105f);
        Color grassDry = new Color(0.26f, 0.24f, 0.14f);
        Color c = Color.Lerp(grassDark, grassDry, Mathf.SmoothStep(0.35f, 0.8f, noise));
        c *= 0.8f + 0.4f * fine;
        float moor = Mathf.SmoothStep(120f, 175f, z);
        c = Color.Lerp(c, new Color(0.23f, 0.21f, 0.14f) * (0.8f + 0.4f * fine), moor * 0.5f);
        float sand = 1f - Mathf.InverseLerp(0.5f, 1.7f, h + (noise - 0.5f) * 0.8f);
        c = Color.Lerp(c, new Color(0.30f, 0.27f, 0.22f) * (0.85f + 0.3f * fine), Mathf.Clamp01(sand));
        float wet = 1f - Mathf.InverseLerp(-0.2f, 0.45f, h);
        c = Color.Lerp(c, new Color(0.09f, 0.10f, 0.11f), Mathf.Clamp01(wet));
        float mud = MarshAt(x, z);
        c = Color.Lerp(c, new Color(0.07f, 0.09f, 0.065f) * (0.8f + 0.5f * fine), Mathf.Clamp01(mud * 1.4f) * 0.85f);
        float slope = 1f - n.y;
        float rock = Mathf.SmoothStep(0.16f, 0.34f, slope);
        c = Color.Lerp(c, new Color(0.20f, 0.20f, 0.21f) * (0.8f + 0.4f * noise), rock);
        float qd = Mathf.Sqrt((x - 98f) * (x - 98f) + (z - 84f) * (z - 84f));
        c = Color.Lerp(new Color(0.28f, 0.27f, 0.26f) * (0.85f + 0.3f * fine), c, Mathf.SmoothStep(17f, 26f, qd));
        float pm = PathMask(x, z);
        if (pm > 0f) c = Color.Lerp(c, new Color(0.30f, 0.26f, 0.20f) * (0.8f + 0.4f * fine), Mathf.SmoothStep(0f, 1f, pm));
        return c;
    }

    static void Classify(float x, float z, float h, float slope, float[] w)
    {
        float nA = TNoise.WorldF(x, z, 55f, 2, 301);
        float nB = TNoise.World(x, z, 17f, 302);
        float nC = TNoise.World(x, z, 5f, 303);
        float nD = TNoise.World(x, z, 1.7f, 304);
        float moor = Mathf.Clamp01(TNoise.Smooth(120f, 175f, z) * 0.7f + TNoise.Smooth(0.58f, 0.78f, nA * 0.7f + nB * 0.3f) * 0.5f);
        float hs = h + (nB - 0.5f) * 0.9f + (nD - 0.5f) * 0.3f;
        float sandF = 1f - TNoise.Smooth(0.45f, 1.7f, hs);
        float shg = TNoise.Smooth(0.5f, 0.72f, nC * 0.65f + nD * 0.35f);
        float ground = 1f - sandF;
        float slopeShg = TNoise.Smooth(0.10f, 0.2f, slope) * (1f - TNoise.Smooth(2.0f, 3.0f, h)) * ground;
        float mud = Mathf.Clamp01(MarshAt(x, z) * 1.7f - 0.05f);
        float rock = TNoise.Smooth(0.17f, 0.36f, slope + (nC - 0.5f) * 0.08f);
        float qdx = x - 98f, qdz = z - 84f;
        rock = Mathf.Max(rock, 1f - TNoise.Smooth(17f, 26f, Mathf.Sqrt(qdx * qdx + qdz * qdz)));
        float path = TNoise.Smooth(0.3f, 0.75f, PathMask(x, z) + (nD - 0.5f) * 0.45f + (nC - 0.5f) * 0.2f);
        float worn = 0f;
        for (int i = 0; i < pads.Length; i++)
        {
            float dx = x - pads[i].x, dz = z - pads[i].z;
            float lim = pads[i].r * 1.1f;
            if (dx > lim || dx < -lim || dz > lim || dz < -lim) continue;
            float d = Mathf.Sqrt(dx * dx + dz * dz);
            worn = Mathf.Max(worn, (1f - TNoise.Smooth(pads[i].r * 0.5f, pads[i].r * 1.05f, d)) * 0.6f * TNoise.Smooth(0.35f, 0.65f, nC));
        }
        path = Mathf.Max(path, worn);
        float lit = TNoise.Smooth(0.58f, 0.78f, TNoise.World(x, z, 26f, 310)) * TNoise.Smooth(1.6f, 2.4f, h) * 0.55f;
        w[0] = ground * (1f - moor) * (1f - lit);
        w[1] = ground * moor * (1f - lit);
        w[2] = sandF * (1f - shg);
        w[3] = sandF * shg + slopeShg;
        w[4] = 0f; w[5] = 0f; w[6] = 0f;
        w[7] = ground * lit;
        float keep = 1f - mud;
        for (int k = 0; k < 8; k++) w[k] *= keep;
        w[4] = mud;
        keep = 1f - rock;
        for (int k = 0; k < 8; k++) w[k] *= keep;
        w[6] = rock;
        keep = 1f - path;
        for (int k = 0; k < 8; k++) w[k] *= keep;
        w[5] = path;
        float sum = 0f;
        for (int k = 0; k < 8; k++) sum += w[k];
        if (sum < 0.0001f) { w[0] = 1f; sum = 1f; }
        float inv = 1f / sum;
        for (int k = 0; k < 8; k++) w[k] *= inv;
    }

    public static void TerrainStamp(float x, float z, float r, float ao, float lit)
    {
        if (stAO == null) return;
        int x0 = Mathf.Max(0, (int)((x - r - TX0) / TSX * SPX)), x1 = Mathf.Min(SPX - 1, (int)((x + r - TX0) / TSX * SPX) + 1);
        int z0 = Mathf.Max(0, (int)((z - r - TZ0) / TSZ * SPZ)), z1 = Mathf.Min(SPZ - 1, (int)((z + r - TZ0) / TSZ * SPZ) + 1);
        for (int pz = z0; pz <= z1; pz++)
            for (int px = x0; px <= x1; px++)
            {
                float wx = TX0 + (px + 0.5f) * TSX / SPX, wz = TZ0 + (pz + 0.5f) * TSZ / SPZ;
                float d = Mathf.Sqrt((wx - x) * (wx - x) + (wz - z) * (wz - z)) / r;
                if (d >= 1f) continue;
                float f = 1f - d * d;
                int i = pz * SPX + px;
                byte a = (byte)(Mathf.Clamp01(ao * f) * 255f), l = (byte)(Mathf.Clamp01(lit * f) * 255f);
                if (a > stAO[i]) stAO[i] = a;
                if (l > stLit[i]) stLit[i] = l;
            }
    }

    static IEnumerator BuildTerrain()
    {
        EnsurePaths();
        treeVars.Clear(); pendTrees.Clear(); terrainMeshes.Clear();
        var grp = Grp("Terrain", Root);
        var shaderMat = Resources.Load<Material>("HollowTerrain");
        Shader tsh = shaderMat != null ? shaderMat.shader : Shader.Find("Hollow/Terrain");
        terrainRich = TerrainTex.Supported(tsh);
        if (terrainRich)
        {
            terrainMat = shaderMat != null ? new Material(shaderMat) : new Material(tsh);
            terrainTex = TerrainTex.Begin();
        }
        FloraMats.Begin();

        tH = new float[(TGX + 1) * (TGZ + 1)];
        float t0 = Time.realtimeSinceStartup;
        for (int z = 0; z <= TGZ; z++)
        {
            float pz = TZ0 + z * TStep;
            for (int x = 0; x <= TGX; x++) tH[z * (TGX + 1) + x] = H(TX0 + x * TStep, pz);
            if (Time.realtimeSinceStartup - t0 > 0.008f) { yield return null; t0 = Time.realtimeSinceStartup; }
        }

        var fallbackMat = terrainRich ? null : Surfaces.Terrain();
        int nv = TCS + 1;
        int gw = TGX + 1;
        for (int cz = 0; cz < TGZ / TCS; cz++)
        {
            for (int cx = 0; cx < TGX / TCS; cx++)
            {
                int gx0 = cx * TCS, gz0 = cz * TCS;
                bool land = false;
                for (int z = 0; z < nv && !land; z += 2)
                    for (int x = 0; x < nv; x += 2)
                        if (tH[(gz0 + z) * gw + gx0 + x] > -0.7f) { land = true; break; }
                if (!land) continue;
                var v = new Vector3[nv * nv];
                var n = new Vector3[nv * nv];
                var uv = new Vector2[nv * nv];
                var col = terrainRich ? null : new Color[nv * nv];
                for (int z = 0; z < nv; z++)
                    for (int x = 0; x < nv; x++)
                    {
                        int gx = gx0 + x, gz = gz0 + z;
                        int g = gz * gw + gx;
                        float px = TX0 + gx * TStep, pz = TZ0 + gz * TStep;
                        float hl = tH[gz * gw + Mathf.Max(gx - 1, 0)], hr = tH[gz * gw + Mathf.Min(gx + 1, TGX)];
                        float hd = tH[Mathf.Max(gz - 1, 0) * gw + gx], hu = tH[Mathf.Min(gz + 1, TGZ) * gw + gx];
                        float sx = (gx == 0 || gx == TGX) ? TStep : 2f * TStep, sz = (gz == 0 || gz == TGZ) ? TStep : 2f * TStep;
                        int i = z * nv + x;
                        v[i] = new Vector3(px, tH[g], pz);
                        n[i] = new Vector3(-(hr - hl) / sx, 1f, -(hu - hd) / sz).normalized;
                        uv[i] = new Vector2(px, pz);
                        if (col != null) col[i] = TerrainColor(px, pz, tH[g], n[i]).linear;
                    }
                var t = new int[TCS * TCS * 6];
                int k = 0;
                for (int z = 0; z < TCS; z++)
                    for (int x = 0; x < TCS; x++)
                    {
                        int i0 = z * nv + x, i1 = i0 + 1, i2 = i0 + nv, i3 = i2 + 1;
                        t[k++] = i0; t[k++] = i2; t[k++] = i1;
                        t[k++] = i1; t[k++] = i2; t[k++] = i3;
                    }
                var mesh = new Mesh { name = "TerrainChunk" };
                mesh.vertices = v; mesh.normals = n; mesh.uv = uv; mesh.triangles = t;
                if (col != null) mesh.colors = col;
                mesh.RecalculateBounds();
                var go = new GameObject("Chunk_" + cx + "_" + cz);
                go.transform.SetParent(grp, false);
                go.AddComponent<MeshFilter>().sharedMesh = mesh;
                go.AddComponent<MeshRenderer>().sharedMaterial = terrainRich ? terrainMat : fallbackMat;
                go.AddComponent<MeshCollider>().sharedMesh = mesh;
                terrainMeshes.Add(mesh);
            }
            yield return null;
        }
        stAO = new byte[SPX * SPZ];
        stLit = new byte[SPX * SPZ];
    }

    static IEnumerator FinishTerrain()
    {
        if (!terrainRich) yield break;
        while (!terrainTex.done) yield return null;
        if (terrainTex.error != null || terrainTex.alb[0] == null)
        {
            Debug.LogWarning("Terrain textures failed: " + terrainTex.error);
            terrainRich = false;
            var fb = Surfaces.Terrain();
            var g = Root.Find("Terrain");
            foreach (Transform c in g)
            {
                var m = c.GetComponent<MeshFilter>().sharedMesh;
                var vs = m.vertices; var ns = m.normals;
                var cols = new Color[vs.Length];
                for (int i = 0; i < vs.Length; i++) cols[i] = TerrainColor(vs[i].x, vs[i].z, vs[i].y, ns[i]).linear;
                m.colors = cols;
                c.GetComponent<MeshRenderer>().sharedMaterial = fb;
            }
            yield break;
        }

        var sA = new byte[SPX * SPZ * 4];
        var sB = new byte[SPX * SPZ * 4];
        var dat = new byte[SPX * SPZ * 4];
        bool bakeDone = false;
        Task.Run(() =>
        {
            Parallel.For(0, SPZ, row =>
            {
                var w = new float[8];
                float wz = TZ0 + (row + 0.5f) * TSZ / SPZ;
                for (int px = 0; px < SPX; px++)
                {
                    float wx = TX0 + (px + 0.5f) * TSX / SPX;
                    float h = TH(wx, wz);
                    float slope = GSlope(wx, wz);
                    Classify(wx, wz, h, slope, w);
                    int si = row * SPX + px;
                    float L = stLit[si] / 255f;
                    if (L > 0f)
                    {
                        float add = L * 0.85f;
                        for (int k = 0; k < 8; k++) w[k] *= 1f - add;
                        w[7] += add;
                    }
                    float nB = TNoise.World(wx, wz, 17f, 302);
                    float wet = Mathf.Clamp01(w[4] * 0.95f + (1f - TNoise.Smooth(-0.25f, 0.5f, h)) * 0.9f + w[5] * 0.28f * TNoise.Smooth(0.45f, 0.75f, nB));
                    float ao = 1f - stAO[si] / 255f * 0.75f;
                    int o = si * 4;
                    sA[o] = (byte)(w[0] * 255f + 0.5f); sA[o + 1] = (byte)(w[1] * 255f + 0.5f); sA[o + 2] = (byte)(w[2] * 255f + 0.5f); sA[o + 3] = (byte)(w[3] * 255f + 0.5f);
                    sB[o] = (byte)(w[4] * 255f + 0.5f); sB[o + 1] = (byte)(w[5] * 255f + 0.5f); sB[o + 2] = (byte)(w[6] * 255f + 0.5f); sB[o + 3] = (byte)(w[7] * 255f + 0.5f);
                    dat[o] = (byte)(ao * 255f); dat[o + 1] = (byte)(wet * 255f); dat[o + 2] = 255; dat[o + 3] = 255;
                }
            });
            bakeDone = true;
        });
        while (!bakeDone) yield return null;

        var arrA = TerrainTex.MakeArray(terrainTex.alb, true);
        yield return null;
        var arrN = TerrainTex.MakeArray(terrainTex.nrm, false);
        yield return null;
        var s0 = SplatTex(sA);
        var s1 = SplatTex(sB);
        var dt = SplatTex(dat);
        var macro = TerrainTex.MakeTex(terrainTex.macro, 256, false);
        var detail = TerrainTex.MakeTex(terrainTex.detail, 256, false);
        terrainMat.SetTexture("_AlbedoArr", arrA);
        terrainMat.SetTexture("_NormalArr", arrN);
        terrainMat.SetTexture("_Splat0", s0);
        terrainMat.SetTexture("_Splat1", s1);
        terrainMat.SetTexture("_DataTex", dt);
        terrainMat.SetTexture("_Macro", macro);
        terrainMat.SetTexture("_Detail", detail);
        terrainMat.SetVector("_Ext", new Vector4(TX0, TZ0, 1f / TSX, 1f / TSZ));
        terrainMat.SetVector("_TileA", new Vector4(0.23f, 0.20f, 0.18f, 0.30f));
        terrainMat.SetVector("_TileB", new Vector4(0.15f, 0.30f, 0.16f, 0.30f));
        terrainMat.SetColor("_Refl", new Color(0.10f, 0.15f, 0.24f, 1f));
        terrainTex = null;
        stAO = null; stLit = null;
        yield return null;
    }

    static Texture2D SplatTex(byte[] data)
    {
        var t = new Texture2D(SPX, SPZ, TextureFormat.RGBA32, false, true);
        t.LoadRawTextureData(data);
        t.wrapMode = TextureWrapMode.Clamp;
        t.filterMode = FilterMode.Bilinear;
        t.Apply(false, true);
        return t;
    }
}
