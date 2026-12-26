// Offline preview of an empty woodland campus. Invoked by views.py.
// X/Z coordinates are full blocks. Y uses half-block cells so benches
// and roof slabs retain their geometry. The camera and lighting operate
// in world units, and the input volume is immutable during rendering.
#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <fstream>
#include <iostream>
#include <thread>
#include <vector>
using namespace std;
struct Vec {
    float x, y, z;
    Vec operator+(Vec a) const { return {x + a.x, y + a.y, z + a.z}; }
    Vec operator-(Vec a) const { return {x - a.x, y - a.y, z - a.z}; }
    Vec operator*(Vec a) const { return {x * a.x, y * a.y, z * a.z}; }
    Vec operator*(float a) const { return {x * a, y * a, z * a}; }
};
float dot(Vec a, Vec b) { return a.x * b.x + a.y * b.y + a.z * b.z; }
Vec cross(Vec a, Vec b) { return {a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x}; }
Vec unit(Vec a) { return a * (1 / sqrtf(dot(a, a))); }
Vec mix(Vec a, Vec b, float t) { return a * (1 - t) + b * t; }
float sat(float x) { return min(1.f, max(0.f, x)); }
float fract(float x) { return x - floorf(x); }
float noise(int x, int y, int z) {
    uint32_t u = uint32_t(x) * 2141283073u + uint32_t(y) * 2876872789u + uint32_t(z) * 1134721903u;
    u ^= u >> 16;
    u *= 0x7feb352d;
    u ^= u >> 15;
    u *= 0x846ca68b;
    u ^= u >> 16;
    return float(u & 65535) * 0.000015258789f;
}

enum Kind { STONE, LEAF, GLASS, WATER, LIGHT, WARM, WOOD, GRASS, STEEL, QUARTZ, DEVICE, MARKER };
struct Element {
    Vec lo, hi;
};
vector<Element> models[2];
struct Mat {
    Vec albedo;
    int kind = 0;
};
array<Mat, 256> palette;
int sx, sy, sz, area;
vector<unsigned char> volume, glow;
bool night;
float distanceLimit;
Vec sun;
int indexOf(int x, int y, int z) { return y * area + z * sx + x; }
bool inside(int x, int y, int z) {
    return unsigned(x) < unsigned(sx) && unsigned(y) < unsigned(sy) && unsigned(z) < unsigned(sz);
}
int sample(int x, int y, int z) { return inside(x, y, z) ? volume[indexOf(x, y, z)] : 0; }
bool glass(int m) { return palette[m].kind == GLASS; }

// Sky light and a warm late-afternoon key. Sun, haze and shadows are
// preview lighting, not a reproduction of Minecraft's light engine.
Vec sky(Vec d) {
    float t = sqrtf(sat(d.y));
    if (night)
        return mix({.065, .108, .19}, {.008, .019, .056}, t);
    Vec out = mix({.82, .90, .99}, {.17, .47, .82}, t);
    float c = sat(dot(d, sun));
    out = out + Vec{1, .75, .46} * (.5f * powf(c, 14) + 1.8f * powf(c, 440));
    return out;
}
struct Hit {
    int id;
    float t;
    Vec n;
    int x, y, z;
};
// Models for the non-full device blocks are tiny. Clip the ray against
// their actual cuboids rather than drawing a solid light at eye height.
Hit deviceHit(int id, Vec o, Vec d, float limit, int x, int y, int z) {
    Hit best{};
    Vec origin = o - Vec{float(x), float(y >> 1), float(z)};
    for (auto &e : models[palette[id].kind - DEVICE]) {
        Vec n{};
        float nearT = 0, farT = limit;
        auto clip = [&](float start, float delta, float a, float b, Vec axis) {
            if (abs(delta) < .000001f)
                return start >= a && start <= b;
            float t0 = (a - start) / delta, t1 = (b - start) / delta;
            if (t0 > t1)
                swap(t0, t1);
            if (t0 > nearT) {
                nearT = t0;
                n = axis * (delta > 0 ? -1 : 1);
            }
            farT = min(farT, t1);
            return farT >= nearT;
        };
        if (clip(origin.x, d.x, e.lo.x, e.hi.x, {1, 0, 0}) &&
            clip(origin.y, d.y, e.lo.y, e.hi.y, {0, 1, 0}) &&
            clip(origin.z, d.z, e.lo.z, e.hi.z, {0, 0, 1})) {
            best = {id, nearT, n, x, y, z};
            limit = nearT;
        }
    }
    return best;
}
// Grid traversal advances to the closest of the three next cell planes.
// A ray leaving a glass surface ignores that material up to its next hit.
Hit march(Vec o, Vec d, float limit, int skip = 0, bool shadow = false) {
    float t = 0;
    if (o.y * 2 >= sy) {
        if (d.y >= -.00001)
            return {};
        t = (.5f * sy - o.y) / d.y + .0001f;
        if (t > limit)
            return {};
    }
    Vec p = o + d * t;
    int x = floorf(p.x), y = floorf(p.y * 2), z = floorf(p.z);
    int ix = d.x > 0 ? 1 : -1, iy = d.y > 0 ? 1 : -1, iz = d.z > 0 ? 1 : -1;
    float dx = 1.f / max(1e-7f, abs(d.x)), dy = .5f / max(1e-7f, abs(d.y)),
          dz = 1.f / max(1e-7f, abs(d.z));
    float tx = t + (ix > 0 ? 1 - fract(p.x) : fract(p.x)) * dx;
    float ty = t + (iy > 0 ? 1 - fract(p.y * 2) : fract(p.y * 2)) * dy;
    float tz = t + (iz > 0 ? 1 - fract(p.z) : fract(p.z)) * dz;
    Vec normal{0, 1, 0};
    while (t < limit && inside(x, y, z)) {
        int id = volume[indexOf(x, y, z)];
        if (id && id != skip && !(shadow && (glass(id) || palette[id].kind == WATER))) {
            if (palette[id].kind < DEVICE)
                return {id, t, normal, x, y, z};
            Hit model = deviceHit(id, o, d, limit, x, y, z);
            if (model.id)
                return model;
        }
        if (tx < ty && tx < tz) {
            x += ix;
            t = tx;
            tx += dx;
            normal = {float(-ix), 0, 0};
        } else if (ty < tz) {
            y += iy;
            t = ty;
            ty += dy;
            normal = {0, float(-iy), 0};
        } else {
            z += iz;
            t = tz;
            tz += dz;
            normal = {0, 0, float(-iz)};
        }
    }
    return {};
}
float opacity(int x, int y, int z) {
    int id = sample(x, y, z);
    if (!id)
        return 0;
    int k = palette[id].kind;
    return k == GLASS ? .15f : k == WATER ? 0.f : k == LEAF ? .68f : 1.f;
}
float ambient(Vec p, Vec n) {
    Vec q = p + n * .017f;
    // Weight the eight cells surrounding a point, ignoring the face itself.
    int x = floorf(q.x), y = floorf(q.y * 2), z = floorf(q.z);
    float u = fract(q.x), v = fract(q.y * 2), w = fract(q.z);
    int ix = u > .5 ? 1 : -1, iy = v > .5 ? 1 : -1, iz = w > .5 ? 1 : -1;
    float a = abs(2 * u - 1), b = abs(2 * v - 1), c = abs(2 * w - 1);
    if (n.y != 0) {
        b = 0;
        iy = 0;
    }
    if (n.x != 0) {
        a = 0;
        ix = 0;
    }
    if (n.z != 0) {
        c = 0;
        iz = 0;
    }
    float occ = a * opacity(x + ix, y, z) + b * opacity(x, y + iy, z) + c * opacity(x, y, z + iz);
    occ += .32f * (a * b * opacity(x + ix, y + iy, z) + a * c * opacity(x + ix, y, z + iz) +
                   b * c * opacity(x, y + iy, z + iz));
    occ += .23f * opacity(x, y + 3, z);
    return 1.f - min(.64f, occ * .38f);
}

// Propagate the dominant warm or cool light at each half-height cell.
// Bit 6 indicates a warm source, low six bits hold remaining range.
void illuminate() {
    glow.assign(volume.size(), 0);
    vector<int> here, next;
    for (int i = 0; i < int(volume.size()); i++) {
        int k = palette[volume[i]].kind;
        if (k == LIGHT || k == WARM || k == DEVICE) {
            here.push_back(i);
            glow[i] = uint8_t(29 + (k == WARM ? 64 : 0));
        }
    }
    for (int pass = 0; pass < 30 && !here.empty(); pass++) {
        next.clear();
        for (int id : here) {
            int y = id / area, m = id - y * area, z = m / sx, x = m - z * sx, g = glow[id], l = g & 63;
            if (l <= 1 || x == 0 || z == 0 || y == 0 || x >= sx - 1 || z >= sz - 1 || y >= sy - 1)
                continue;
            auto spread = [&](int j, int cost) {
                int v = volume[j];
                if (v && !glass(v) && palette[v].kind != WATER)
                    return;
                int drop = cost + (v ? 1 : 0);
                if ((glow[j] & 63) < l - drop) {
                    glow[j] = g - drop;
                    next.push_back(j);
                }
            };
            spread(id - 1, 2);
            spread(id + 1, 2);
            spread(id - sx, 2);
            spread(id + sx, 2);
            spread(id + area, 1);
            spread(id - area, 1);
        }
        here.swap(next);
    }
}
Vec lamp(Vec p) {
    int x = floorf(p.x - .5f), y = floorf(p.y * 2 - .5f), z = floorf(p.z - .5f);
    float u = p.x - .5f - x, v = p.y * 2 - .5f - y, w = p.z - .5f - z;
    Vec total{};
    for (int a = 0; a < 2; a++)
        for (int b = 0; b < 2; b++)
            for (int c = 0; c < 2; c++) {
                if (!inside(x + a, y + b, z + c))
                    continue;
                int g = glow[indexOf(x + a, y + b, z + c)];
                if (!g)
                    continue;
                float e = (g & 63) / 29.f;
                float weight = (a ? u : 1 - u) * (b ? v : 1 - v) * (c ? w : 1 - w);
                total = total + (g & 64 ? Vec{1.6, .88, .36} : Vec{.47, 1.05, 1.27}) *
                                    (e * e * e * weight * 1.18f);
            }
    return total;
}

// Keep upper controllers sparse instead of allocating hundreds of empty
// voxel layers. The bounding sphere rejects most rays before the model test.
struct HighMarker {
    int x, y, z, id;
    Vec fromEye;
};
vector<HighMarker> highMarkers;

Vec trace(Vec o, Vec d, int bounce, int skip, float jitter, float az) {
    Hit h = march(o, d, distanceLimit, skip);
    if (bounce == 0) {
        for (const auto &marker : highMarkers) {
            float t = dot(marker.fromEye, d);
            if (t < 0 || t > (h.id ? h.t : distanceLimit) + 1)
                continue;
            Vec offset = marker.fromEye - d * t;
            if (dot(offset, offset) > 1)
                continue;
            Hit hit =
                deviceHit(marker.id, o, d, h.id ? h.t : distanceLimit, marker.x, marker.y, marker.z);
            if (hit.id)
                h = hit;
        }
    }
    if (!h.id)
        return sky(d);
    Vec p = o + d * h.t, n = h.n;
    Mat m = palette[h.id];
    Vec surface = m.albedo;
    float block = noise(h.x, h.y >> 1, h.z);
    float u = fract(n.x ? p.z : p.x), v = fract(n.y ? p.z : p.y);
    float edge = min({u, v, 1 - u, 1 - v});
    float grain = noise(int(p.x * 16), int(p.y * 16), int(p.z * 16));
    float relief = 1 + (block - .5f) * .08f;
    float detail = sat(1 - h.t / 100.f);
    if (m.kind == LEAF || m.kind == GRASS) {
        relief = 1 + (block - .5f) * .32f + (grain - .5f) * (.17f + detail * .68f);
        if (m.kind == LEAF && grain < .14)
            relief *= .67f;
    } else if (m.kind == WOOD) {
        relief *= 1 + .15f * (noise(int(v * 16), h.y, h.z) - .5f) - .15f * (edge < .035f);
    } else if (m.kind == STEEL || m.kind == QUARTZ) {
        relief *= 1 - .085f * (edge < .019f) * detail;
    } else {
        relief *= 1 + (grain - .5f) * .16f * detail - .11f * (edge < .033f) * detail;
    }
    surface = surface * relief;
    float ao = ambient(p, n);
    float ndotl = max(0.f, dot(n, sun));
    Vec light;
    if (night) {
        light = Vec{.15, .23, .39} * (.70f + .30f * n.y) + lamp(p + n * .48f);
    } else {
        float shade = 0;
        if (ndotl > .01) {
            Vec dir = unit(sun + Vec{jitter * .022f, az * .022f, .0f});
            shade = march(p + n * .004f, dir, 85, 0, true).id ? 0 : ndotl;
        }
        light = Vec{.45, .57, .72} * (.7f + .27f * n.y + .055f * n.x) + Vec{1.23, 1.06, .81} * shade;
    }
    Vec col = surface * light * ao;
    if (m.kind >= DEVICE) {
        col = n.y > .5f ? surface * 1.1f : Vec{.08, .11, .15};
    } else if (m.kind == LIGHT || m.kind == WARM) {
        float e = 1.f - .38f * (edge < .095f);
        col = m.albedo * ((night ? 3.f : 1.45f) * e);
    } else if (m.kind == WATER) {
        float x = p.x, z = p.z;
        Vec wave = unit(n + Vec{.021f * sinf(1.4f * x + .7f * z) + .016f * (grain - .5f), 0,
                                .027f * sinf(.9f * x + 1.3f * z)});
        Vec ref = d - wave * (2 * dot(d, wave));
        Vec view = bounce < 1 ? trace(p + n * .012f, ref, bounce + 1, h.id, jitter, az) : sky(ref);
        float f = .21f + .56f * powf(1 - abs(dot(n, d)), 3);
        col = mix(col * 1.18f, view, f);
    } else if (m.kind == GLASS) {
        float f = .25f + .4f * powf(1 - abs(dot(n, d)), 3);
        Vec ref = d - n * (2 * dot(n, d));
        Vec through = bounce < 2 ? trace(p + d * .01f, d, bounce + 1, h.id, jitter, az) : col;
        col = mix(through * Vec{.74, .89, .94}, col * 1.47f, .36f);
        col = mix(col, sky(ref), f * (edge < .05f ? .86f : .36f));
    }
    float haze = sat(h.t / distanceLimit);
    float fog = (night ? .18f : .26f) * haze + .42f * powf(haze, 4.f);
    return mix(col, sky(d), fog);
}

uint8_t channel(float x) {
    float c = max(0.f, x);
    c = c * (1.f + .23f * c) / (1.f + .56f * c);
    return roundf(255 * powf(sat(c), .49f));
}

int main(int argc, char **argv) {
    if (argc < 3)
        return 1;
    ifstream in(argv[1], ios::binary);
    int w, h, aa, threads;
    Vec eye, target;
    float fov;
    in >> sx >> sy >> sz >> w >> h >> aa >> threads >> night >> distanceLimit >> fov;
    in >> eye.x >> eye.y >> eye.z >> target.x >> target.y >> target.z >> sun.x >> sun.y >> sun.z;
    int count;
    in >> count;
    if (!in || sx < 1 || sy < 1 || sz < 1 || sx > 2048 || sz > 2048 || sy > 128 || w < 1 || w > 4096 ||
        h < 1 || h > 4096 || aa < 1 || aa > 4 || threads < 1 || threads > 64 || count < 1 ||
        count > 255 || distanceLimit < 1 || distanceLimit > 1024 || fov <= 0 || fov >= 180 ||
        dot(sun, sun) < 1e-5f || dot(target - eye, target - eye) < 1e-5f || abs(eye.x) > 4096 ||
        abs(eye.z) > 4096 || abs(eye.y) > 4096 || (eye.x == target.x && eye.z == target.z)) {
        cerr << "Invalid preview header\n";
        return 2;
    }
    for (int i = 0; i < count; i++) {
        int id, r, g, b, k;
        in >> id >> r >> g >> b >> k;
        if (!in || id < 1 || id > count || k < 0 || k > MARKER)
            return 2;
        Vec c = Vec{float(r), float(g), float(b)} * (1.f / 255.f);
        palette.at(id) = {c * c, k};
    }
    for (auto &model : models) {
        int n;
        in >> n;
        if (!in || n < 1 || n > 256)
            return 2;
        model.resize(n);
        for (auto &e : model)
            in >> e.lo.x >> e.lo.y >> e.lo.z >> e.hi.x >> e.hi.y >> e.hi.z;
    }
    int markerCount;
    if (!(in >> markerCount) || markerCount < 0 || markerCount > 4096)
        return 2;
    for (int i = 0; i < markerCount; i++) {
        int x, y, z, id;
        if (!(in >> x >> y >> z >> id) || x < 0 || x >= sx || z < 0 || z >= sz || y < sy || y > 1024 ||
            id < 1 || id > count || palette[id].kind != MARKER)
            return 2;
        highMarkers.push_back({x, y, z, id, Vec{x + .5f, y * .5f + .25f, z + .5f} - eye});
    }
    if (in.get() != '\n')
        return 2;
    area = sx * sz;
    volume.resize(area * sy);
    if (!in.read((char *)volume.data(), volume.size()))
        return 2;
    sun = unit(sun);
    if (night)
        illuminate();
    Vec forward = unit(target - eye), right = unit(cross(forward, {0, 1, 0})),
        up = cross(right, forward);
    float scale = tanf(fov * 0.00872664626f) * 2 / w;
    vector<uint8_t> rgb(w * h * 3);
    // Assign complete scan lines. Jitter is indexed by pixel and subsample
    // only, never by worker, so thread counts produce the same image.
    atomic<int> next{0};
    vector<thread> workers;
    for (int k = 0; k < threads; k++)
        workers.emplace_back([&] {
            for (int y = next++; y < h; y = next++) {
                for (int x = 0; x < w; x++) {
                    Vec col{};
                    for (int a = 0; a < aa; a++)
                        for (int b = 0; b < aa; b++) {
                            float j = noise(x, y, a * aa + b) - .5f,
                                  z = noise(y, x, 199 + a * aa + b) - .5f;
                            float u = (x + (a + .5f + .56f * j) / aa - w * .5f) * scale;
                            float v = (h * .5f - y - (b + .5f + .56f * z) / aa) * scale;
                            Vec d = unit(forward + right * u + up * v);
                            col = col + trace(eye, d, 0, 0, j, z);
                        }
                    col = col * (1.f / (aa * aa));
                    int pos = (y * w + x) * 3;
                    rgb[pos] = channel(col.x);
                    rgb[pos + 1] = channel(col.y);
                    rgb[pos + 2] = channel(col.z);
                }
            }
        });
    for (auto &t : workers)
        t.join();
    ofstream out(argv[2], ios::binary);
    out.write((char *)rgb.data(), rgb.size());
    return !out;
}
