#version 150

// End of SRParasites (SWORD ONLY — completely separate renderer from Tooltip!)
// Rock-solid steady camera (ZERO wobble/bobbing/roll) gliding straight forward above ground
// along an infinitely tiled strip of the real 1.12.2 save 新的世界- (48x32x48 parasite biome).
// Super shaders: crisp voxel sun shadows, volumetric crimson god rays, mirror blood-water
// reflections, towering Y=33 real save parasite trees, white & #E2E260 yellow beacons,
// periodic pale-white lightning flashes, Ultimate Sword black border + 2-pass B&W glint.

uniform sampler2D Sampler0; // 16x16 Ultimate sword border (R=0) + interior mask (R=1)
uniform sampler2D Sampler1; // 384x192 baked 48x32x48 real save (新的世界-) voxel atlas
uniform sampler2D Sampler2; // 128x128 monochrome grayscale enchantment glint
uniform float Time;
uniform float TimeMillis;
uniform float EdgeFlag;

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

#define MAX_STEPS 96
#define SHADOW_STEPS 24
#define REFL_STEPS 32
#define GODRAY_STEPS 6

float hash11(float p) {
    p = fract(p * 0.1031);
    p *= p + 33.33;
    p *= p + p;
    return fract(p);
}

float hash21(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float noise2(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(hash21(i), hash21(i + vec2(1.0, 0.0)), f.x),
        mix(hash21(i + vec2(0.0, 1.0)), hash21(i + vec2(1.0, 1.0)), f.x),
        f.y
    );
}

float fbmClouds(vec2 p) {
    float v = 0.0;
    float a = 0.52;
    mat2 rot = mat2(0.80, 0.60, -0.60, 0.80);
    for (int i = 0; i < 4; i++) {
        v += a * noise2(p);
        p = rot * p * 2.05 + vec2(11.3, 5.7);
        a *= 0.5;
    }
    return v;
}

float computeLightning(float t) {
    float period = 7.4;
    float cyc = floor(t / period);
    float phase = fract(t / period) * period;
    float jitter = hash11(cyc * 17.31 + 2.7) * 2.0;
    float lt = phase - (3.5 + jitter);
    if (lt < 0.0 || lt > 0.70) return 0.0;
    float f1 = exp(-pow((lt - 0.04) / 0.04, 2.0));
    float f2 = 0.90 * exp(-pow((lt - 0.17) / 0.07, 2.0));
    float tail = 0.42 * exp(-max(0.0, lt - 0.18) * 5.0) * step(0.14, lt);
    return clamp(max(max(f1, f2), tail), 0.0, 1.0);
}

// ---------- Positive modulo helper for 48-block tiled real save ----------
int posMod48(int v) {
    int m = v % 48;
    return m < 0 ? m + 48 : m;
}

int fetchTiledSave(ivec3 p) {
    if (p.y < 0 || p.y >= 32) return 0;
    int segZ = int(floor(float(p.z) / 48.0));
    int lz = posMod48(p.z);
    if ((segZ & 1) != 0) lz = 47 - lz;
    // Shift X by +30 so the real save's tallest Y=33 parasite towers (x=34..44) loom RIGHT beside the path!
    int lx = posMod48(abs(p.x) + 30 + (segZ & 3) * 11);
    int col = p.y & 7;
    int row = p.y >> 3;
    vec4 tex = texelFetch(Sampler1, ivec2(col * 48 + lx, row * 48 + lz), 0);
    return int(tex.r * 255.0 + 0.5);
}

// ---------- Infinite Tiled Strip of 新的世界- Parasite Biome (x in [-3..3] ALWAYS clear) ----------
int mapVoxel(ivec3 p) {
    if (p.y < 0) return 1;
    if (p.y > 33) return 0;

    if (p.y == 0) {
        float wave = sin(float(p.z) * 0.09) * 2.2;
        float fx = float(p.x) + wave;
        if (fx >= 8.0 && fx <= 22.0) return 11; // Crimson mirror blood-reflecting lake (Image 1!)
        if (fx <= -13.0 && fx >= -22.0 && sin(float(p.z) * 0.06 + 1.1) > -0.15) return 11;
        int sm0 = fetchTiledSave(p);
        if (sm0 >= 1 && sm0 <= 6) return sm0;
        float r = hash21(vec2(p.xz));
        if (r > 0.78) return 5;
        if (r > 0.54) return 2;
        return 1;
    }

    // Guaranteed clear walking lane at x in [-3..3], y >= 1 (camera at y=2.6 NEVER clips!)
    int ax = abs(p.x);
    if (ax <= 3) {
        if (p.y == 1 && ax >= 2 && hash21(vec2(p.xz) * 1.17 + 3.1) > 0.42) return 9;
        return 0;
    }

    // Genuine baked blocks from 新的世界- tiled seamlessly on both flanks (including Y=33 parasite towers!)
    int sm = fetchTiledSave(p);
    if (sm > 0) return sm;

    // Extra iconic branching SRP candelabra silhouettes & glowing beacons on outer banks
    int cellX = int(floor(float(p.x) / 7.0));
    int cellZ = int(floor(float(p.z) / 7.0));
    vec2 cell = vec2(float(cellX), float(cellZ));
    float seed = hash21(cell + vec2(13.7, 29.3));
    if (seed > 0.52) {
        int tx = cellX * 7 + 2 + int(floor(hash21(cell + 1.9) * 3.0));
        int tz = cellZ * 7 + 2 + int(floor(hash21(cell + 7.3) * 3.0));
        if (abs(tx) >= 5) {
            int dx = p.x - tx;
            int dz = p.z - tz;
            int topY = 9 + int(floor(hash21(cell + 4.1) * 10.0));
            if (dx == 0 && dz == 0 && p.y <= topY) return (p.y >= topY - 2) ? 4 : 3;
            if (p.y >= 4 && p.y <= topY + 2) {
                if ((p.y == topY - 1 || p.y == topY - 4) && ((abs(dx) <= 2 && dz == 0) || (abs(dz) <= 2 && dx == 0))) return 4;
                if (p.y >= topY && p.y <= topY + 2 && ((abs(dx) == 2 && dz == 0) || (seed > 0.78 && abs(dz) == 2 && dx == 0))) return 4;
            }
            if (seed > 0.87 && p.y == 3 && dx == (p.x > 0 ? -1 : 1) && dz == 0) {
                return (seed > 0.935) ? 7 : 8;
            }
        }
    }

    if (p.y == 1) {
        float wave = sin(float(p.z) * 0.09) * 2.2;
        float fx = float(p.x) + wave;
        bool isWater = (fx >= 8.0 && fx <= 22.0) || (fx <= -13.0 && fx >= -22.0 && sin(float(p.z) * 0.06 + 1.1) > -0.15);
        if (!isWater && hash21(vec2(p.xz) * 1.31 + 5.7) > 0.36) return 9;
    }

    return 0;
}

void getMaterial(int mat, vec3 pos, vec3 nor, out vec3 albedo, out vec3 emissive) {
    vec2 uv = (abs(nor.y) > 0.5) ? pos.xz : ((abs(nor.x) > 0.5) ? pos.zy : pos.xy);
    vec2 px = floor(fract(uv) * 16.0);
    float h = hash21(px + vec2(float(mat) * 41.0, floor(pos.x * 3.0 + pos.z * 11.0)));
    float grain = 0.72 + 0.42 * h;
    emissive = vec3(0.0);

    if (mat == 1) {
        albedo = vec3(0.11, 0.095, 0.095) * grain;
        if (h > 0.86) albedo = vec3(0.42, 0.06, 0.08);
    } else if (mat == 2) {
        albedo = mix(vec3(0.13, 0.12, 0.12), vec3(0.32, 0.05, 0.06), step(0.42, h)) * grain;
    } else if (mat == 3) {
        float bark = 0.62 + 0.38 * sin(px.x * 1.7 + hash21(vec2(px.x, 3.0)) * 3.0);
        albedo = mix(vec3(0.17, 0.075, 0.065), vec3(0.42, 0.11, 0.08), step(0.54, h)) * bark;
    } else if (mat == 4) {
        albedo = vec3(0.26, 0.09, 0.085) * grain;
    } else if (mat == 5) {
        albedo = vec3(0.13, 0.115, 0.11) * grain;
        if (h > 0.80) albedo = vec3(0.58, 0.46, 0.32);
    } else if (mat == 6) {
        albedo = vec3(0.36, 0.14, 0.12) * grain;
        emissive = vec3(0.22, 0.03, 0.04);
    } else if (mat == 7) {
        float pulse = 0.88 + 0.20 * sin(Time * 3.5 + pos.z * 0.4);
        albedo = vec3(0.98, 0.94, 0.92);
        emissive = vec3(1.90, 1.75, 1.70) * pulse;
    } else if (mat == 8) {
        float pulse = 0.88 + 0.20 * sin(Time * 4.2 + pos.z * 0.6);
        albedo = vec3(0.886, 0.886, 0.376);
        emissive = vec3(1.85, 1.82, 0.42) * pulse;
    } else if (mat == 9) {
        float streak = 0.55 + 0.45 * sin(px.x * 1.5 + Time * 2.0 + pos.z);
        albedo = mix(vec3(0.30, 0.025, 0.025), vec3(0.86, 0.16, 0.09), streak * clamp(fract(pos.y) + 0.25, 0.0, 1.0));
        emissive = vec3(0.16, 0.015, 0.01) * streak;
    } else {
        albedo = vec3(0.12, 0.10, 0.10) * grain;
    }
}

bool castVoxelRay(vec3 ro, vec3 rd, int maxSteps, bool hitWater, out float outT, out vec3 outNor, out int outMat, out ivec3 outVoxel) {
    ivec3 pos = ivec3(floor(ro));
    vec3 safeRd = vec3(
        abs(rd.x) < 1e-5 ? 1e-5 : rd.x,
        abs(rd.y) < 1e-5 ? 1e-5 : rd.y,
        abs(rd.z) < 1e-5 ? 1e-5 : rd.z
    );
    vec3 invRd = 1.0 / safeRd;
    vec3 stepSign = sign(safeRd);
    ivec3 stepI = ivec3(stepSign);
    vec3 sideDist = (vec3(pos) - ro + 0.5 + stepSign * 0.5) * invRd;
    vec3 deltaDist = abs(invRd);
    vec3 mask = vec3(0.0);

    for (int i = 0; i < maxSteps; i++) {
        int m = mapVoxel(pos);
        if (m > 0 && (hitWater || m != 11)) {
            vec3 mini = (vec3(pos) - ro + 0.5 - 0.5 * stepSign) * invRd;
            float th = max(0.0, max(mini.x, max(mini.y, mini.z)));
            if (m == 9) {
                vec3 hp = ro + rd * th;
                float sway = sin(Time * 2.2 + float(pos.x) * 0.7 + float(pos.z) * 0.5) * 0.12 * fract(hp.y);
                vec2 f = fract(hp.xz + vec2(sway, -sway * 0.5)) - 0.5;
                if (min(abs(f.x), abs(f.y)) < 0.22) {
                    outT = th;
                    outNor = -mask * stepSign;
                    if (dot(outNor, outNor) < 0.5) outNor = vec3(0.0, 1.0, 0.0);
                    outMat = m;
                    outVoxel = pos;
                    return true;
                }
            } else {
                outT = th;
                outNor = -mask * stepSign;
                if (dot(outNor, outNor) < 0.5) outNor = vec3(0.0, 1.0, 0.0);
                outMat = m;
                outVoxel = pos;
                return true;
            }
        }
        mask = step(sideDist.xyz, sideDist.yzx) * step(sideDist.xyz, sideDist.zxy);
        sideDist += mask * deltaDist;
        pos += ivec3(mask) * stepI;
        if (pos.y < -1 && rd.y < 0.0) break;
        if (pos.y > 34 && rd.y > 0.0) break;
    }
    outT = -1.0;
    outNor = vec3(0.0, 1.0, 0.0);
    outMat = 0;
    outVoxel = ivec3(0);
    return false;
}

float castSunShadow(vec3 ro, vec3 sunDir) {
    ivec3 pos = ivec3(floor(ro));
    vec3 safeRd = vec3(
        abs(sunDir.x) < 1e-5 ? 1e-5 : sunDir.x,
        abs(sunDir.y) < 1e-5 ? 1e-5 : sunDir.y,
        abs(sunDir.z) < 1e-5 ? 1e-5 : sunDir.z
    );
    vec3 invRd = 1.0 / safeRd;
    vec3 stepSign = sign(safeRd);
    ivec3 stepI = ivec3(stepSign);
    vec3 sideDist = (vec3(pos) - ro + 0.5 + stepSign * 0.5) * invRd;
    vec3 deltaDist = abs(invRd);
    for (int i = 0; i < SHADOW_STEPS; i++) {
        int m = mapVoxel(pos);
        if (m > 0 && m != 9 && m != 11) return 0.12;
        vec3 mask = step(sideDist.xyz, sideDist.yzx) * step(sideDist.xyz, sideDist.zxy);
        sideDist += mask * deltaDist;
        pos += ivec3(mask) * stepI;
        if (pos.y > 33) break;
    }
    return 1.0;
}

vec3 renderSky(vec3 rd, vec3 sunDir, float lightning) {
    float up = clamp(rd.y, 0.0, 1.0);
    vec3 horizonRed = vec3(1.00, 0.44, 0.28);
    vec3 midRed     = vec3(0.98, 0.15, 0.05);
    vec3 zenithRed  = vec3(0.62, 0.03, 0.015);
    vec3 skyNormal = mix(horizonRed, midRed, smoothstep(0.0, 0.32, up));
    skyNormal = mix(skyNormal, zenithRed, smoothstep(0.30, 0.90, up));

    vec2 cloudUV = rd.xz / (max(rd.y, 0.04) + 0.16) * 1.25 + vec2(Time * 0.035, Time * 0.02);
    float c1 = fbmClouds(cloudUV);
    float c2 = fbmClouds(cloudUV * 2.2 - vec2(Time * 0.025, -Time * 0.015));
    float clouds = smoothstep(0.28, 0.78, c1 * 0.72 + c2 * 0.28);

    vec3 sky = mix(skyNormal * 0.80, mix(vec3(0.38, 0.02, 0.015), vec3(1.00, 0.46, 0.20), clouds), smoothstep(0.02, 0.24, up));

    float sunDot = max(dot(rd, sunDir), 0.0);
    sky += vec3(1.0, 0.55, 0.25) * pow(sunDot, 12.0) * 0.85;
    sky += vec3(1.0, 0.85, 0.65) * smoothstep(0.994, 0.999, sunDot) * 1.5;

    if (rd.y > 0.18 && lightning < 0.5) {
        vec2 sg = rd.xz / (rd.y + 0.15) * 13.0;
        vec2 sid = floor(sg);
        vec2 sf = fract(sg) - 0.5;
        float sh = hash21(sid + vec2(9.1, 2.7));
        if (sh > 0.95) {
            float star = smoothstep(0.11, 0.015, abs(sf.x) + abs(sf.y)) * (0.65 + 0.35 * sin(Time * 4.0 + sh * 60.0));
            sky = mix(sky, vec3(0.90, 0.65, 1.00), star * 0.95);
        }
    }

    float az = atan(rd.z, rd.x);
    float ridge = 0.05 + 0.06 * noise2(vec2(az * 4.0, 1.3)) + 0.025 * noise2(vec2(az * 9.5, 4.7));
    if (rd.y < ridge && rd.y > -0.02) {
        float mb = smoothstep(ridge, ridge - 0.016, rd.y);
        sky = mix(sky, mix(vec3(0.65, 0.28, 0.24), vec3(0.86, 0.78, 0.82), lightning), mb * 0.60);
    }

    vec3 skyFlash = mix(vec3(0.95, 0.88, 0.93), vec3(1.0, 0.98, 1.0), clouds * 0.65);
    return mix(sky, skyFlash, lightning);
}

// ---------- Steady Super-Shader Parasite Strip (ZERO camera shake / ZERO wobble!) ----------
vec3 renderSteadySwordScene(vec2 uv) {
    vec2 p = vec2(uv.x * 2.0 - 1.0, (1.0 - uv.y) * 2.0 - 1.0);
    float lightning = computeLightning(Time);

    // Rock-solid steady forward glide right above the ground: NO bob, NO sway, NO roll!
    vec3 ro = vec3(0.0, 2.55, Time * 2.2);
    vec3 ww = normalize(vec3(0.0, -0.04, 1.0));
    vec3 uu = vec3(1.0, 0.0, 0.0);
    vec3 vv = cross(ww, uu);
    vec3 rd = normalize(p.x * uu + p.y * vv + 1.42 * ww);

    vec3 sunDir = normalize(vec3(0.42, 0.36, 0.83));
    vec3 skyCol = renderSky(rd, sunDir, lightning);
    vec3 fogCol = mix(vec3(0.96, 0.34, 0.22), vec3(0.93, 0.85, 0.90), lightning);

    float t; vec3 nor; int mat; ivec3 vox;
    bool hit = castVoxelRay(ro, rd, MAX_STEPS, true, t, nor, mat, vox);

    vec3 col = skyCol;
    float maxRayT = hit ? min(t, 46.0) : 46.0;

    if (hit) {
        vec3 hitPos = ro + rd * t;
        if (mat == 11) {
            vec2 wp = hitPos.xz;
            float rip1 = sin(wp.x * 2.8 + Time * 2.4) * cos(wp.y * 2.3 - Time * 1.9);
            float rip2 = sin(wp.x * 6.2 - wp.y * 4.5 + Time * 3.5) * 0.42;
            vec3 wNor = normalize(vec3((rip1 + rip2) * 0.05, 1.0, (rip1 - rip2) * 0.05));
            vec3 rRd = reflect(rd, wNor);
            rRd.y = max(rRd.y, 0.015);
            vec3 reflCol = renderSky(rRd, sunDir, lightning);
            float rt; vec3 rNor; int rMat; ivec3 rVox;
            if (castVoxelRay(hitPos + vec3(0.0, 0.05, 0.0), rRd, REFL_STEPS, false, rt, rNor, rMat, rVox)) {
                vec3 rAlb, rEm;
                getMaterial(rMat, hitPos + rRd * rt, rNor, rAlb, rEm);
                vec3 darkRefl = rAlb * mix(vec3(0.22, 0.06, 0.05), vec3(0.85, 0.78, 0.82), lightning) + rEm * 0.9;
                reflCol = mix(darkRefl, reflCol, 1.0 - exp(-rt * 0.04));
            }
            float fresnel = 0.32 + 0.68 * pow(1.0 - clamp(dot(-rd, wNor), 0.0, 1.0), 3.0);
            col = mix(mix(vec3(0.22, 0.02, 0.015), vec3(0.45, 0.36, 0.40), lightning), reflCol, fresnel);
            float spec = pow(max(dot(rRd, sunDir), 0.0), 36.0);
            col += mix(vec3(1.0, 0.42, 0.18), vec3(1.0, 0.96, 1.0), lightning) * spec * 0.75;
        } else {
            vec3 albedo, emissive;
            getMaterial(mat, hitPos, nor, albedo, emissive);
            ivec3 upN = vox + ivec3(floor(nor + 0.5));
            ivec3 t1 = (abs(nor.y) > 0.5) ? ivec3(1, 0, 0) : ivec3(0, 1, 0);
            ivec3 t2 = (abs(nor.z) > 0.5) ? ivec3(1, 0, 0) : ivec3(0, 0, 1);
            float occ = 0.0;
            if (mapVoxel(upN + t1) > 0) occ += 1.0;
            if (mapVoxel(upN - t1) > 0) occ += 1.0;
            if (mapVoxel(upN + t2) > 0) occ += 1.0;
            if (mapVoxel(upN - t2) > 0) occ += 1.0;
            float ao = 1.0 - occ * 0.16;

            float ndl = max(dot(nor, sunDir), 0.0);
            float sha = (ndl > 0.01) ? castSunShadow(hitPos + nor * 0.04, sunDir) : 0.18;
            float skyL = 0.5 + 0.5 * nor.y;
            vec3 hVec = normalize(sunDir - rd);
            float wetSpec = pow(max(dot(nor, hVec), 0.0), 22.0) * sha * 0.35;

            vec3 normalLit = albedo * (
                vec3(0.14, 0.035, 0.035) * skyL +
                vec3(1.15, 0.32, 0.18) * ndl * sha +
                vec3(0.08, 0.025, 0.025)
            ) * ao + vec3(1.0, 0.32, 0.18) * wetSpec;
            vec3 flashLit = albedo * (
                vec3(1.50, 1.38, 1.44) * (0.45 + 0.55 * skyL) +
                vec3(1.45, 1.32, 1.38) * ndl * (0.35 + 0.65 * sha)
            ) * ao;
            col = mix(normalLit, flashLit, lightning) + emissive;
        }
        float fogAmt = 1.0 - exp(-t * t * 0.00050 - t * 0.017);
        col = mix(col, fogCol, clamp(fogAmt, 0.0, 0.94));
    }

    float sunAlign = pow(max(dot(rd, sunDir), 0.0), 3.0);
    float godRay = 0.0;
    float jitter = hash21(uv * 512.0 + fract(Time));
    for (int g = 0; g < GODRAY_STEPS; g++) {
        float gt = (float(g) + jitter) / float(GODRAY_STEPS) * maxRayT;
        vec3 gp = ro + rd * gt;
        if (gp.y > 0.5 && gp.y < 18.0) godRay += castSunShadow(gp, sunDir);
    }
    godRay /= float(GODRAY_STEPS);
    col += mix(vec3(1.0, 0.34, 0.16), vec3(0.98, 0.92, 0.96), lightning) * godRay * (0.12 + 0.42 * sunAlign) * (maxRayT / 46.0);

    col = (col * (2.51 * col + 0.03)) / (col * (2.43 * col + 0.59) + 0.14);
    return clamp(col, 0.0, 1.0);
}

vec3 applyUltimateBWGlint(vec3 baseCol, vec2 uv, float strength) {
    float s1 = mod(TimeMillis, 3000.0) / 3000.0;
    float a1 = radians(-50.0);
    mat2 r1 = mat2(cos(a1), -sin(a1), sin(a1), cos(a1));
    vec2 uv1 = r1 * (uv * 3.2) + vec2(s1, 0.0);
    float g1 = texture(Sampler2, fract(uv1)).r;

    float s2 = mod(TimeMillis, 4873.0) / 4873.0;
    float a2 = radians(10.0);
    mat2 r2 = mat2(cos(a2), -sin(a2), sin(a2), cos(a2));
    vec2 uv2 = r2 * (uv * 3.2) + vec2(-s2, 0.0);
    float g2 = texture(Sampler2, fract(uv2)).r;

    vec3 col = mix(baseCol, vec3(0.745), clamp(g1 * 0.72 * strength, 0.0, 1.0));
    col = mix(col, vec3(0.412), clamp(g2 * 0.58 * strength, 0.0, 1.0));
    return col;
}

void main() {
    vec4 mask = texture(Sampler0, texCoord0);
    if (mask.a < 0.5) {
        discard;
    }

    vec3 finalCol;
    if (EdgeFlag > 0.5 || mask.r < 0.5) {
        finalCol = applyUltimateBWGlint(vec3(0.015), texCoord0, 1.0);
    } else {
        vec3 worldCol = renderSteadySwordScene(texCoord0);
        finalCol = applyUltimateBWGlint(worldCol, texCoord0, 0.22);
    }

    fragColor = vec4(finalCol, 1.0) * vertexColor;
}
