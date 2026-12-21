using System.Collections;
using System.Collections.Generic;
using UnityEngine;
using UnityEngine.Rendering;

public static class FloraMats
{
    public static bool Ok;
    public static FloraTexData data;
    public static Material Foliage, Grass, GrassDense, Solid;
    public static Material[] Bark = new Material[3];
    public static Material Driftwood;
    static Material baseMat;
    static Shader sh;
    static bool built;

    public static void Begin()
    {
        baseMat = Resources.Load<Material>("HollowFlora");
        sh = baseMat != null ? baseMat.shader : Shader.Find("Hollow/Flora");
        built = false;
        Ok = sh != null && sh.isSupported;
        if (Ok) data = FloraTex.Begin();
    }

    static Material New()
    {
        return baseMat != null ? new Material(baseMat) : new Material(sh);
    }

    public static bool Ready { get { return !Ok || built || (data != null && data.done); } }

    public static void Finish()
    {
        if (built || !Ok) return;
        built = true;
        if (data.error != null || data.barkA[0] == null) { Ok = false; return; }
        var atlas = FloraTex.MakeAtlas(data);
        Foliage = New();
        Foliage.SetTexture("_MainTex", atlas);
        Foliage.SetFloat("_Cull", 0f); Foliage.SetFloat("_Cutoff", 0.42f); Foliage.SetFloat("_Wind", 0.07f);
        Foliage.SetFloat("_Trans", 0.7f); Foliage.SetFloat("_Smooth", 0.05f); Foliage.SetFloat("_AlphaToMask", 1f);
        Grass = New();
        Grass.SetTexture("_MainTex", atlas);
        Grass.SetFloat("_Cull", 0f); Grass.SetFloat("_Cutoff", 0.4f); Grass.SetFloat("_Wind", 0.2f);
        Grass.SetFloat("_Trans", 0.35f); Grass.SetFloat("_Smooth", 0.04f); Grass.SetFloat("_AlphaToMask", 1f);
        Grass.SetFloat("_FadeStart", 36f); Grass.SetFloat("_FadeEnd", 62f);
        GrassDense = new Material(Grass);
        GrassDense.SetFloat("_FadeStart", 18f); GrassDense.SetFloat("_FadeEnd", 32f);
        var white = new Texture2D(2, 2, TextureFormat.RGBA32, false, false);
        white.SetPixels32(new[] { new Color32(255, 255, 255, 255), new Color32(255, 255, 255, 255), new Color32(255, 255, 255, 255), new Color32(255, 255, 255, 255) });
        white.Apply();
        Solid = New();
        Solid.SetTexture("_MainTex", white);
        Solid.SetFloat("_Smooth", 0.25f);
        for (int i = 0; i < 3; i++)
        {
            var m = New();
            m.SetTexture("_MainTex", TerrainTex.MakeTex(data.barkA[i], FloraTexData.Bark, true));
            m.SetTexture("_BumpMap", TerrainTex.MakeTex(data.barkN[i], FloraTexData.Bark, false));
            m.SetFloat("_NormalAmt", 1.3f); m.SetFloat("_Smooth", 0.25f);
            Bark[i] = m;
        }
        Driftwood = new Material(Bark[0]);
        Driftwood.SetColor("_Tint", new Color(2.2f, 2.0f, 1.8f, 1f));
        data = null;
    }
}

public class FloraLod : MonoBehaviour
{
    public readonly List<GameObject> dense = new List<GameObject>();
    public readonly List<Vector3> centers = new List<Vector3>();
    float t;

    void Update()
    {
        t -= Time.deltaTime;
        if (t > 0f) return;
        t = 0.4f;
        var c = Camera.main;
        if (c == null) return;
        Vector3 p = c.transform.position;
        for (int i = 0; i < dense.Count; i++)
        {
            if (dense[i] == null) continue;
            Vector3 d = centers[i] - p; d.y = 0f;
            bool on = d.sqrMagnitude < 46f * 46f;
            if (dense[i].activeSelf != on) dense[i].SetActive(on);
        }
    }
}

public static partial class World
{
    sealed class TreeVar { public Mesh[] lod = new Mesh[3]; }
    sealed class CellMb { public Mb g = new Mb(); public Mb d = new Mb(); public Vector3 c; }

    static System.Random frng;
    static readonly Dictionary<int, List<TreeVar>> treeVars = new Dictionary<int, List<TreeVar>>();
    static float Fr(float a, float b) { return a + (b - a) * (float)frng.NextDouble(); }
    static float Fr() { return (float)frng.NextDouble(); }

    static Material BarkMat(int i) { return FloraMats.Ok ? FloraMats.Bark[i] : mWoodDark; }

    static List<TreeVar> Vars(int kind, int n, int seed0, float h)
    {
        List<TreeVar> l;
        if (treeVars.TryGetValue(kind, out l)) return l;
        l = new List<TreeVar>();
        for (int i = 0; i < n; i++)
        {
            var v = new TreeVar();
            for (int k = 0; k < 3; k++) v.lod[k] = FloraKit.Tree(kind, seed0 + i, h, k, FloraMats.Ok);
            l.Add(v);
        }
        treeVars[kind] = l;
        return l;
    }

    static int BarkFor(int kind) { return kind == 1 ? 2 : (kind == 2 ? 1 : 0); }

    static GameObject PlaceTree(Transform parent, int kind, TreeVar v, Vector3 pos, float scale, float yaw)
    {
        var root = new GameObject("Tree");
        root.transform.SetParent(parent, false);
        root.transform.position = pos;
        root.transform.rotation = Quaternion.Euler(Fr(-3f, 3f), yaw, Fr(-3f, 3f));
        root.transform.localScale = Vector3.one * scale;
        var mats = new[] { BarkMat(BarkFor(kind)), FloraMats.Ok ? FloraMats.Foliage : BarkMat(BarkFor(kind)) };
        var rends = new Renderer[3];
        for (int i = 0; i < 3; i++)
        {
            var go = new GameObject("L" + i);
            go.transform.SetParent(root.transform, false);
            go.AddComponent<MeshFilter>().sharedMesh = v.lod[i];
            var mr = go.AddComponent<MeshRenderer>();
            mr.sharedMaterials = mats;
            rends[i] = mr;
        }
        var lg = root.AddComponent<LODGroup>();
        lg.SetLODs(new[] { new LOD(0.2f, new[] { rends[0] }), new LOD(0.07f, new[] { rends[1] }), new LOD(0.02f, new[] { rends[2] }) });
        lg.RecalculateBounds();
        var cc = root.AddComponent<CapsuleCollider>();
        cc.radius = 0.3f; cc.height = 3.2f; cc.center = new Vector3(0f, 1.6f, 0f);
        TerrainStamp(pos.x, pos.z, 3.4f * scale, 0.5f, 0.95f);
        TerrainStamp(pos.x, pos.z, 6.5f * scale, 0.0f, 0.55f);
        return root;
    }

    struct PendTree { public Transform p; public Vector3 pos; public float h; public int seed; }
    static readonly List<PendTree> pendTrees = new List<PendTree>();

    static void Tree(Transform p, Vector3 pos, float h, int seed)
    {
        pendTrees.Add(new PendTree { p = p, pos = pos, h = h, seed = seed });
    }

    static int FloraCell(float x, float z)
    {
        int cx = Mathf.Clamp(Mathf.FloorToInt((x - TX0) / 28f), 0, 11), cz = Mathf.Clamp(Mathf.FloorToInt((z - TZ0) / 28f), 0, 9);
        return cx * 100 + cz;
    }

    static CellMb Cell(Dictionary<int, CellMb> map, float x, float z)
    {
        int key = FloraCell(x, z);
        CellMb c;
        if (!map.TryGetValue(key, out c))
        {
            c = new CellMb();
            int cx = key / 100, cz = key % 100;
            c.c = new Vector3(TX0 + (cx + 0.5f) * 28f, 0f, TZ0 + (cz + 0.5f) * 28f);
            map[key] = c;
        }
        return c;
    }

    static void Clump(Mb mb, Vector3 p, float w, float h, int tile, Color32 col, int cards, float bend, float flex)
    {
        Vector4 rect = FloraTex.TileRect(tile);
        float yaw = Fr(0f, 6.283f);
        for (int i = 0; i < cards; i++)
        {
            float a = yaw + i * (3.1416f / cards);
            Vector3 right = new Vector3(Mathf.Cos(a), 0f, Mathf.Sin(a));
            Vector3 fwd = new Vector3(-right.z, 0f, right.x) * (Fr() < 0.5f ? 1f : -1f);
            Vector3 n = (Vector3.up * 0.85f + fwd * 0.15f).normalized;
            mb.Card(p, right, Vector3.up, w, h, rect, col, n, 0f, flex, 0, 3, bend * h, fwd);
        }
    }

    static Color32 Jit(float r, float g, float b, float k)
    {
        float q = 1f + (Fr() - 0.5f) * k;
        return new Color32((byte)Mathf.Clamp(r * q * 255f, 0f, 255f), (byte)Mathf.Clamp(g * q * 255f, 0f, 255f), (byte)Mathf.Clamp(b * q * 255f, 0f, 255f), 255);
    }

    static bool Quarry(float x, float z, float m)
    {
        float qx = x - 98f, qz = z - 84f;
        return qx * qx + qz * qz < m * m;
    }

    static IEnumerator BuildFlora(Transform g)
    {
        frng = new System.Random(7741);
        while (!FloraMats.Ready) yield return null;
        FloraMats.Finish();
        yield return null;

        var trees = Grp("Trees", g);
        var shrubs = Grp("Shrubs", g);
        var rocks = Grp("Rocks", g);
        var pebs = Grp("Pebbles", g);
        var props = Grp("Props", g);
        var placed = new List<Vector3>();

        var oaks = Vars(0, 4, 1, 4.6f); yield return null;
        var pines = Vars(1, 3, 11, 5.2f); yield return null;
        var birches = Vars(2, 3, 21, 5.6f); yield return null;
        var snags = Vars(3, 3, 31, 4.4f); yield return null;

        for (int i = 0; i < pendTrees.Count; i++)
        {
            var pt = pendTrees[i];
            PlaceTree(pt.p, 0, oaks[Mathf.Abs(pt.seed) % oaks.Count], pt.pos, pt.h / 4.6f, Fr(0f, 360f));
            placed.Add(new Vector3(pt.pos.x, 0f, pt.pos.z));
        }
        pendTrees.Clear();
        float[] fixedTrees = { 10, 47, 4.6f, -12, 50, 4.2f, 22, 40, 4.4f, -20, 66, 4.8f, 38, 70, 3.8f, -36, 50, 4.2f, 14, 78, 5f, -10, 74, 4.6f, 20, 100, 4f, -4, 24, 3.6f, 9, 15, 3.8f };
        for (int i = 0; i + 2 < fixedTrees.Length; i += 3)
        {
            float x = fixedTrees[i], z = fixedTrees[i + 1];
            PlaceTree(trees, 0, oaks[i / 3 % oaks.Count], new Vector3(x, GH(x, z) - 0.05f, z), fixedTrees[i + 2] / 4.6f, Fr(0f, 360f));
            placed.Add(new Vector3(x, 0f, z));
        }
        int count = 0, tries = 0;
        while (count < 170 && tries < 12000)
        {
            tries++;
            float x = Fr(-142f, 142f), z = Fr(-6f, 228f);
            float h = GH(x, z);
            float marsh = MarshAt(x, z);
            if (h < 1.1f || h > 12f || !OpenGround(x, z, 2.4f) || Quarry(x, z, 28f)) continue;
            if (marsh > 0.5f) continue;
            if (GSlope(x, z) > 0.12f) continue;
            float cluster = TNoise.World(x, z, 38f, 401);
            if (cluster < 0.42f && Fr() > 0.12f) continue;
            bool tooClose = false;
            for (int k = 0; k < placed.Count; k++)
            {
                float dx = placed[k].x - x, dz = placed[k].z - z;
                if (dx * dx + dz * dz < 10f) { tooClose = true; break; }
            }
            if (tooClose) continue;
            float roll = Fr();
            int kind;
            if (marsh > 0.15f) kind = 3;
            else if (h < 3.3f) kind = roll < 0.65f ? 1 : (roll < 0.85f ? 3 : 0);
            else if (z > 120f) kind = roll < 0.4f ? 3 : (roll < 0.7f ? 0 : 1);
            else kind = roll < 0.42f ? 0 : (roll < 0.68f ? 2 : (roll < 0.84f ? 1 : 3));
            List<TreeVar> vs = kind == 0 ? oaks : (kind == 1 ? pines : (kind == 2 ? birches : snags));
            float sc = Fr(0.72f, 1.22f);
            PlaceTree(trees, kind, vs[frng.Next(vs.Count)], new Vector3(x, h - 0.05f, z), sc, Fr(0f, 360f));
            placed.Add(new Vector3(x, 0f, z));
            count++;
            if (count % 12 == 0) yield return null;
        }

        var shrubVars = new List<Mesh>[2];
        for (int i = 0; i < 2; i++)
        {
            shrubVars[i] = new List<Mesh>();
            for (int k = 0; k < 3; k++) shrubVars[i].Add(FloraKit.Shrub(i == 0 ? 4 : 5, 40 + k * 3 + i, i == 0 ? 1.1f : 0.9f, 0));
        }
        yield return null;
        var shrubCells = new Dictionary<int, Transform>();
        var shrubMats = new[] { BarkMat(0), FloraMats.Ok ? FloraMats.Foliage : BarkMat(0) };
        count = 0; tries = 0;
        while (count < 260 && tries < 9000)
        {
            tries++;
            float x = Fr(-148f, 148f), z = Fr(-20f, 226f);
            float h = GH(x, z);
            if (h < 0.9f || h > 10f || !OpenGround(x, z, 1.2f) || Quarry(x, z, 24f) || MarshAt(x, z) > 0.3f) continue;
            if (GSlope(x, z) > 0.2f) continue;
            float cl = TNoise.World(x, z, 14f, 405);
            if (cl < 0.5f && Fr() > 0.08f) continue;
            int kindI = (z > 110f || h < 2.2f) ? 1 : (Fr() < 0.75f ? 0 : 1);
            var mesh = shrubVars[kindI][frng.Next(3)];
            float s = Fr(0.8f, 1.5f);
            var go = new GameObject("Shrub");
            go.transform.SetParent(CellGroup(shrubCells, shrubs, x, z), false);
            go.transform.position = new Vector3(x, h - 0.05f, z);
            go.transform.rotation = Quaternion.Euler(0f, Fr(0f, 360f), 0f);
            go.transform.localScale = new Vector3(s, s * Fr(0.8f, 1.2f), s);
            go.AddComponent<MeshFilter>().sharedMesh = mesh;
            go.AddComponent<MeshRenderer>().sharedMaterials = shrubMats;
            var sc = go.AddComponent<SphereCollider>(); sc.radius = 0.5f; sc.center = new Vector3(0f, 0.5f, 0f);
            TerrainStamp(x, z, 1.6f * s, 0.35f, 0.5f);
            count++;
            if (count % 20 == 0) yield return null;
        }
        CombineChildren(shrubs);
        yield return null;

        var rockBig = new Mesh[7]; var rockSmall = new Mesh[7]; var rockHull = new Mesh[7];
        for (int i = 0; i < 7; i++)
        {
            rockBig[i] = FloraKit.Rock(100 + i * 13, 0.75f, 3);
            rockSmall[i] = FloraKit.Rock(100 + i * 13, 0.75f, 2);
            rockHull[i] = FloraKit.RockHull(100 + i * 13, 0.75f);
        }
        yield return null;
        var rockMat = Surfaces.Surf("rock", new Color(0.30f, 0.30f, 0.315f), 0.18f, 0.6f, 1f, 0.07f);
        var rockCells = new Dictionary<int, Transform>();
        count = 0; tries = 0;
        while (count < 320 && tries < 10000)
        {
            tries++;
            float x = Fr(-150f, 150f), z = Fr(-26f, 228f);
            float h = GH(x, z);
            if (h < -0.9f || h > 13f) continue;
            bool shore = h < 1.4f;
            float slope = Mathf.Abs(GH(x + 1f, z) - h) + Mathf.Abs(GH(x, z + 1f) - h);
            bool take = (shore && Fr() < 0.5f) || (slope > 0.7f && Fr() < 0.7f) || Fr() < 0.04f;
            if (!take || !OpenGround(x, z, 0.8f)) continue;
            if (MarshAt(x, z) > 0.4f && Fr() < 0.7f) continue;
            float s = Fr(0.35f, shore ? 1.7f : 1.1f);
            if (slope > 1.0f) s *= 1.5f;
            int vi = frng.Next(7);
            var go = MeshObj(CellGroup(rockCells, rocks, x, z), s > 0.65f ? rockBig[vi] : rockSmall[vi], new Vector3(x, h - 0.12f * s, z),
                Quaternion.Euler(Fr(-8f, 8f), Fr(0f, 360f), Fr(-8f, 8f)), new Vector3(s, s * Fr(0.7f, 1.1f), s), rockMat, false);
            var mc = go.AddComponent<MeshCollider>(); mc.sharedMesh = rockHull[vi]; mc.convex = true;
            Tag(go, "stone");
            TerrainStamp(x, z, 1.3f * s + 0.4f, 0.55f, 0.0f);
            count++;
            if (count % 25 == 0) yield return null;
        }
        float[] st = { -58, 22, 4.5f, 54, 30, 3.6f, -62, 84, 5f, 44, 118, 4f, -34, 126, 4.8f, 20, -24, 3.2f, -22, -22, 3.8f, 62, 70, 4.4f, -50, 112, 3.4f, 10, 138, 5f, 72, 8, 3.8f, -66, -6, 3.5f,
                       -140, 60, 4.2f, -142, 110, 4.8f, 142, 60, 4.5f, 140, 112, 4.2f, -70, 170, 4.4f, 92, 214, 4.6f, 20, 234, 5f, -34, 220, 4f, 80, 158, 4.2f };
        var far = Grp("Far", rocks);
        for (int i = 0; i + 2 < st.Length; i += 3)
            MeshObj(far, rockBig[(i / 3) % 7], new Vector3(st[i], -0.6f, st[i + 1]), Quaternion.Euler(0f, Fr(0f, 360f), 0f), new Vector3(st[i + 2], st[i + 2] * 1.6f, st[i + 2]), rockMat, false);
        CombineChildren(rocks);
        yield return null;

        var pebMesh = new Mesh[3];
        for (int i = 0; i < 3; i++) pebMesh[i] = FloraKit.Rock(300 + i * 7, 0.55f, 1);
        var pebCells = new Dictionary<int, Transform>();
        var pebMat = Surfaces.Surf("rock", new Color(0.36f, 0.35f, 0.34f), 0.3f, 1.2f, 1f, 0.05f);
        count = 0; tries = 0;
        while (count < 900 && tries < 20000)
        {
            tries++;
            float x = Fr(-150f, 150f), z = Fr(-26f, 228f);
            float h = GH(x, z);
            if (h < -0.15f || h > 3f) continue;
            float pm = PathMask(x, z);
            bool edge = pm > 0.03f && pm < 0.6f;
            bool beach = h < 1.5f && MarshAt(x, z) < 0.3f && TNoise.World(x, z, 6f, 407) > 0.45f;
            if (!edge && !beach) continue;
            if (!edge && Fr() > 0.6f) continue;
            float s = Fr(0.04f, 0.15f);
            MeshObj(CellGroup(pebCells, pebs, x, z), pebMesh[frng.Next(3)], new Vector3(x, h + s * 0.1f - 0.02f, z),
                Quaternion.Euler(Fr(-15f, 15f), Fr(0f, 360f), Fr(-15f, 15f)), new Vector3(s * Fr(0.9f, 1.5f), s * 0.7f, s), pebMat, false);
            count++;
            if (count % 60 == 0) yield return null;
        }
        CombineChildren(pebs);
        yield return null;

        if (FloraMats.Ok)
        {
            var cells = new Dictionary<int, CellMb>();
            count = 0; tries = 0;
            while (count < 24000 && tries < 90000)
            {
                tries++;
                float x = Fr(-150f, 150f), z = Fr(-26f, 228f);
                float h = GH(x, z);
                if (h < 0.75f || MarshAt(x, z) > 0.3f || Quarry(x, z, 21f)) continue;
                if (!OpenGround(x, z, 0.5f)) continue;
                if (GSlope(x, z) > 0.22f) continue;
                float dens = 0.3f + 0.7f * TNoise.World(x, z, 9f, 402);
                if (h < 1.8f) dens *= 0.55f;
                if (Fr() > dens) continue;
                float dryN = TNoise.World(x, z, 40f, 403);
                bool dry = z > 118f ? dryN > 0.3f : dryN > 0.62f;
                int tile = h < 1.7f ? FloraTex.TReed : (dry ? FloraTex.TDry : FloraTex.TGrass);
                float w = Fr(0.6f, 1.0f), hh = tile == FloraTex.TReed ? Fr(0.5f, 0.95f) : Fr(0.34f, 0.7f);
                Color32 col = dry ? Jit(0.9f, 0.85f, 0.7f, 0.35f) : Jit(0.9f, 1f, 0.85f, 0.35f);
                var cell = Cell(cells, x, z);
                Clump(cell.g, new Vector3(x, h - 0.03f, z), w, hh, tile, col, 2, Fr(0.05f, 0.25f), 1f);
                count++;
                if (count % 600 == 0) yield return null;
            }
            count = 0; tries = 0;
            while (count < 20000 && tries < 80000)
            {
                tries++;
                float x = Fr(-110f, 110f), z = Fr(-20f, 220f);
                float h = GH(x, z);
                if (h < 1.0f || MarshAt(x, z) > 0.3f || Quarry(x, z, 21f)) continue;
                if (!OpenGround(x, z, 0.4f)) continue;
                if (GSlope(x, z) > 0.2f) continue;
                if (Fr() > 0.3f + 0.7f * TNoise.World(x, z, 7f, 404)) continue;
                float dryN = TNoise.World(x, z, 40f, 403);
                bool dry = z > 118f ? dryN > 0.3f : dryN > 0.62f;
                int tile = dry ? FloraTex.TDry : FloraTex.TGrass;
                var cell = Cell(cells, x, z);
                Clump(cell.d, new Vector3(x, h - 0.03f, z), Fr(0.5f, 0.85f), Fr(0.3f, 0.6f), tile, dry ? Jit(0.9f, 0.85f, 0.7f, 0.35f) : Jit(0.9f, 1f, 0.85f, 0.35f), 2, Fr(0.05f, 0.25f), 1f);
                count++;
                if (count % 600 == 0) yield return null;
            }
            count = 0; tries = 0;
            while (count < 520 && tries < 20000)
            {
                tries++;
                float x = Fr(-140f, 140f), z = Fr(-6f, 226f);
                float h = GH(x, z);
                if (h < 1.7f || MarshAt(x, z) > 0.2f || Quarry(x, z, 24f) || !OpenGround(x, z, 1.0f)) continue;
                if (TNoise.World(x, z, 22f, 408) < 0.5f && Fr() > 0.1f) continue;
                var cell = Cell(cells, x, z);
                Vector3 p = new Vector3(x, h - 0.03f, z);
                Vector4 rect = FloraTex.TileRect(FloraTex.TFern);
                int fr = 6;
                float yaw0 = Fr(0f, 6.283f), sz = Fr(0.8f, 1.3f);
                for (int f = 0; f < fr; f++)
                {
                    float a = yaw0 + f * 6.283f / fr + Fr(-0.2f, 0.2f);
                    Vector3 fwd = new Vector3(Mathf.Cos(a), 0f, Mathf.Sin(a));
                    Vector3 right = new Vector3(-fwd.z, 0f, fwd.x);
                    Vector3 upv = (Vector3.up * 0.8f + fwd * 0.45f).normalized;
                    Vector3 n = (Vector3.up * 0.8f + fwd * 0.2f).normalized;
                    cell.g.Card(p + fwd * 0.06f, right, upv, 0.8f * sz, 1.0f * sz, rect, Jit(0.95f, 1f, 0.9f, 0.3f), n, 0f, 1f, 0, 3, 0.45f * sz, fwd);
                }
                TerrainStamp(x, z, 1.1f, 0.2f, 0.4f);
                count++;
                if (count % 40 == 0) yield return null;
            }
            count = 0; tries = 0;
            while (count < 420 && tries < 15000)
            {
                tries++;
                float x = Fr(-110f, 140f), z = Fr(100f, 226f);
                float h = GH(x, z);
                if (h < 1.8f || MarshAt(x, z) > 0.2f || Quarry(x, z, 24f) || !OpenGround(x, z, 0.8f)) continue;
                if (TNoise.World(x, z, 16f, 409) < 0.45f && Fr() > 0.1f) continue;
                var cell = Cell(cells, x, z);
                Clump(cell.g, new Vector3(x, h - 0.03f, z), Fr(0.7f, 1.1f), Fr(0.4f, 0.7f), FloraTex.THeather, Jit(1f, 1f, 1f, 0.25f), 3, 0.08f, 0.8f);
                count++;
            }
            count = 0; tries = 0;
            while (count < 700 && tries < 15000)
            {
                tries++;
                float x = Fr(-140f, 140f), z = Fr(-10f, 226f);
                float h = GH(x, z);
                if (h < 1.6f || MarshAt(x, z) > 0.2f || Quarry(x, z, 24f) || !OpenGround(x, z, 0.6f)) continue;
                if (TNoise.World(x, z, 11f, 410) < 0.58f && Fr() > 0.05f) continue;
                var cell = Cell(cells, x, z);
                Clump(cell.g, new Vector3(x, h - 0.03f, z), Fr(0.35f, 0.55f), Fr(0.3f, 0.55f), FloraTex.TFlower, Jit(1f, 1f, 1f, 0.2f), 2, 0.1f, 0.9f);
                count++;
            }
            yield return null;

            count = 0; tries = 0;
            while (count < 5500 && tries < 24000)
            {
                tries++;
                float x = Fr(-142f, -46f), z = Fr(38f, 132f);
                if (MarshAt(x, z) < 0.25f) continue;
                float h = GH(x, z);
                if (h < -0.15f || h > 1.3f) continue;
                if (NearWalk(x, z, 1.7f) || !OpenGround(x, z, 1f)) continue;
                var cell = Cell(cells, x, z);
                bool cat = Fr() < 0.07f;
                Clump(cell.g, new Vector3(x, h - 0.03f, z), cat ? Fr(0.5f, 0.8f) : Fr(0.7f, 1.2f), cat ? Fr(1.1f, 1.7f) : Fr(0.9f, 1.8f), cat ? FloraTex.TCattail : FloraTex.TReed, Jit(0.8f, 0.9f, 0.7f, 0.35f), 2, Fr(0.1f, 0.35f), 1f);
                count++;
                if (count % 500 == 0) yield return null;
            }
            yield return null;

            var gcont = Grp("GrassCells", g);
            var lod = gcont.gameObject.AddComponent<FloraLod>();
            foreach (var kv in cells)
            {
                if (kv.Value.g.V.Count > 0)
                {
                    var go = new GameObject("G" + kv.Key);
                    go.transform.SetParent(gcont, false);
                    go.AddComponent<MeshFilter>().sharedMesh = kv.Value.g.ToMesh("GrassCell");
                    var mr = go.AddComponent<MeshRenderer>();
                    mr.sharedMaterial = FloraMats.Grass;
                    mr.shadowCastingMode = ShadowCastingMode.Off;
                }
                if (kv.Value.d.V.Count > 0)
                {
                    var go = new GameObject("D" + kv.Key);
                    go.transform.SetParent(gcont, false);
                    go.AddComponent<MeshFilter>().sharedMesh = kv.Value.d.ToMesh("GrassDense");
                    var mr = go.AddComponent<MeshRenderer>();
                    mr.sharedMaterial = FloraMats.GrassDense;
                    mr.shadowCastingMode = ShadowCastingMode.Off;
                    go.SetActive(false);
                    lod.dense.Add(go);
                    lod.centers.Add(kv.Value.c);
                }
                yield return null;
            }

            var mush = new Mesh[3];
            for (int i = 0; i < 3; i++) mush[i] = FloraKit.Mushroom(i + 1);
            var mcells = new Dictionary<int, Transform>();
            count = 0; tries = 0;
            while (count < 170 && tries < 8000)
            {
                tries++;
                float x = Fr(-140f, 140f), z = Fr(-6f, 226f);
                float h = GH(x, z);
                if (h < 1.6f || MarshAt(x, z) > 0.2f || Quarry(x, z, 24f) || !OpenGround(x, z, 0.8f)) continue;
                if (TNoise.World(x, z, 20f, 411) < 0.55f) continue;
                for (int k = 0; k < 1 + frng.Next(4); k++)
                {
                    float mx = x + Fr(-0.5f, 0.5f), mz = z + Fr(-0.5f, 0.5f);
                    float s = Fr(0.6f, 1.6f);
                    MeshObj(CellGroup(mcells, props, mx, mz), mush[frng.Next(3)], new Vector3(mx, GH(mx, mz) - 0.01f, mz), Quaternion.Euler(Fr(-8f, 8f), Fr(0f, 360f), Fr(-8f, 8f)), Vector3.one * s, FloraMats.Solid, false);
                }
                count++;
            }
            CombineChildren(props);
        }
        yield return null;

        var logCells = new Dictionary<int, Transform>();
        var logs = Grp("Logs", g);
        count = 0; tries = 0;
        while (count < 80 && tries < 9000)
        {
            tries++;
            float x = Fr(-142f, 142f), z = Fr(-20f, 226f);
            float h = GH(x, z);
            bool beach = h > 0.2f && h < 0.95f;
            bool wood = h > 1.8f && h < 9f && TNoise.World(x, z, 38f, 401) > 0.45f && MarshAt(x, z) < 0.3f;
            if (!beach && !wood) continue;
            if (!OpenGround(x, z, 1.0f) || Quarry(x, z, 22f)) continue;
            bool stump = wood && Fr() < 0.4f;
            float len = stump ? Fr(0.3f, 0.7f) : Fr(1.6f, 3.6f), rad = stump ? Fr(0.2f, 0.4f) : Fr(0.07f, beach ? 0.14f : 0.22f);
            var go = new GameObject(stump ? "Stump" : "Log");
            go.transform.SetParent(CellGroup(logCells, logs, x, z), false);
            go.transform.position = new Vector3(x, h + (stump ? 0f : rad * 0.55f), z);
            go.transform.rotation = Quaternion.Euler(stump ? 0f : Fr(-4f, 4f), Fr(0f, 360f), 0f);
            go.AddComponent<MeshFilter>().sharedMesh = FloraKit.Log(frng.Next(1000), len, rad, stump);
            go.AddComponent<MeshRenderer>().sharedMaterial = beach ? (FloraMats.Ok ? FloraMats.Driftwood : mWoodPale) : BarkMat(0);
            var cc = go.AddComponent<CapsuleCollider>();
            if (stump) { cc.direction = 1; cc.radius = rad; cc.height = len; cc.center = new Vector3(0f, len * 0.4f, 0f); }
            else { cc.direction = 2; cc.radius = rad; cc.height = len; cc.center = new Vector3(0f, 0f, len * 0.5f); }
            TerrainStamp(x, z, len * 0.6f + 0.5f, 0.35f, wood ? 0.6f : 0f);
            count++;
            if (count % 10 == 0) yield return null;
        }
    }
}
