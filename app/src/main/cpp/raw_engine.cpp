#include <jni.h>
#include <android/bitmap.h>
#include <android/log.h>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <cmath>
#include <vector>
#include <algorithm>
#include <thread>

#define LOG_TAG "OneShotRawEngine"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

inline float clampf(float v, float lo, float hi) {
    return v < lo ? lo : (v > hi ? hi : v);
}

inline uint8_t toSrgbByte(float linearVal) {
    float c = clampf(linearVal, 0.0f, 1.0f);
    float srgb = (c <= 0.0031308f)
        ? (12.92f * c)
        : (1.055f * std::pow(c, 1.0f / 2.4f) - 0.055f);
    int iv = static_cast<int>(srgb * 255.0f + 0.5f);
    return static_cast<uint8_t>(iv < 0 ? 0 : (iv > 255 ? 255 : iv));
}

// Returns Bayer color channel at (x, y): 0 = R, 1 = Gr/Gb (Green), 2 = B
// cfaPattern: 0=RGGB, 1=GRBG, 2=GBRG, 3=BGGR
inline int bayerColorAt(int x, int y, int cfaPattern) {
    int px = x & 1;
    int py = y & 1;
    switch (cfaPattern) {
        case 0: // RGGB
            if (py == 0) return (px == 0) ? 0 : 1;
            else         return (px == 0) ? 1 : 2;
        case 1: // GRBG
            if (py == 0) return (px == 0) ? 1 : 0;
            else         return (px == 0) ? 2 : 1;
        case 2: // GBRG
            if (py == 0) return (px == 0) ? 1 : 2;
            else         return (px == 0) ? 0 : 1;
        case 3: // BGGR
            if (py == 0) return (px == 0) ? 2 : 1;
            else         return (px == 0) ? 1 : 0;
        default:
            if (py == 0) return (px == 0) ? 0 : 1;
            else         return (px == 0) ? 1 : 2;
    }
}

// Returns 2x2 sub-phase index (0..3) for 4-element black level subtraction
inline int bayerSubPhase(int x, int y) {
    return ((y & 1) << 1) | (x & 1);
}

inline int reflectCoord(int i, int limit) {
    if (i < 0) return -i;
    if (i >= limit) return 2 * limit - 2 - i;
    return i;
}

// Stage 3 + 4 + 5: Normalize raw uint16 Bayer array into linear [0..1] float Bayer plane
void normalizeBayerPlane(
    const uint16_t* raw,
    float* normOut,
    int width,
    int height,
    const float blackLevel[4],
    float whiteLevel
) {
    float invRange[4];
    for (int p = 0; p < 4; ++p) {
        float denom = whiteLevel - blackLevel[p];
        invRange[p] = (denom > 1.0f) ? (1.0f / denom) : (1.0f / 1023.0f);
    }

    for (int y = 0; y < height; ++y) {
        const uint16_t* rowIn = raw + static_cast<size_t>(y) * width;
        float* rowOut = normOut + static_cast<size_t>(y) * width;
        int py = (y & 1) << 1;
        for (int x = 0; x < width; ++x) {
            int phase = py | (x & 1);
            float v = (static_cast<float>(rowIn[x]) - blackLevel[phase]) * invRange[phase];
            rowOut[x] = clampf(v, 0.0f, 1.25f); // retain slight headroom for WB highlight recovery
        }
    }
}

// Stage 6: Malvar-He-Cutler (2004) 5x5 gradient-corrected linear demosaicing
void demosaicMalvar(
    const float* bayer,
    float* rgbOut, // interleaved 3 floats per pixel (R, G, B)
    int width,
    int height,
    int cfaPattern
) {
    auto at = [&](int x, int y) -> float {
        int rx = reflectCoord(x, width);
        int ry = reflectCoord(y, height);
        return bayer[static_cast<size_t>(ry) * width + rx];
    };

    int numThreads = std::min(4, std::max(1, static_cast<int>(std::thread::hardware_concurrency())));
    std::vector<std::thread> workers;

    auto workerFn = [&](int yStart, int yEnd) {
        for (int y = yStart; y < yEnd; ++y) {
            float* outRow = rgbOut + static_cast<size_t>(y) * width * 3;
            for (int x = 0; x < width; ++x) {
                int c = bayerColorAt(x, y, cfaPattern);
                float center = at(x, y);
                float r = 0.0f, g = 0.0f, b = 0.0f;

                if (c == 1) {
                    // Pixel is Green. Determine whether horizontal neighbors are Red or Blue.
                    g = center;
                    int leftColor = bayerColorAt(reflectCoord(x - 1, width), y, cfaPattern);
                    float horiz =
                        4.0f * (at(x - 1, y) + at(x + 1, y)) +
                        5.0f * center -
                        (at(x - 2, y) + at(x + 2, y) + at(x, y - 2) + at(x, y + 2)) +
                        0.5f * (at(x - 1, y - 1) + at(x + 1, y - 1) + at(x - 1, y + 1) + at(x + 1, y + 1));
                    // Wait: exact Malvar-He-Cutler weights for R/B at G locations:
                    // Kernel (sum = 8):
                    //        -1
                    //   -1    4   -1
                    // -1  4   5   4  -1   (Wait: horizontal 4s, vertical -1s, corners -1s -> 5 + 8 - 5 = 8!)
                    float hInterp = (
                        5.0f * center +
                        4.0f * (at(x - 1, y) + at(x + 1, y)) -
                        1.0f * (at(x - 2, y) + at(x + 2, y) +
                                at(x - 1, y - 1) + at(x + 1, y - 1) +
                                at(x - 1, y + 1) + at(x + 1, y + 1)) +
                        0.5f * (at(x, y - 2) + at(x, y + 2))
                    ) * 0.125f;

                    float vInterp = (
                        5.0f * center +
                        4.0f * (at(x, y - 1) + at(x, y + 1)) -
                        1.0f * (at(x, y - 2) + at(x, y + 2) +
                                at(x - 1, y - 1) + at(x + 1, y - 1) +
                                at(x - 1, y + 1) + at(x + 1, y + 1)) +
                        0.5f * (at(x - 2, y) + at(x + 2, y))
                    ) * 0.125f;

                    if (leftColor == 0) {
                        r = hInterp;
                        b = vInterp;
                    } else {
                        b = hInterp;
                        r = vInterp;
                    }
                } else {
                    // Pixel is Red (c == 0) or Blue (c == 2)
                    // Green at R/B location (Malvar kernel, sum = 8):
                    //          -1
                    //           2
                    //   -1  2   4   2  -1
                    //           2
                    //          -1
                    g = (
                        4.0f * center +
                        2.0f * (at(x - 1, y) + at(x + 1, y) + at(x, y - 1) + at(x, y + 1)) -
                        1.0f * (at(x - 2, y) + at(x + 2, y) + at(x, y - 2) + at(x, y + 2))
                    ) * 0.125f;

                    // Opposite chroma (B at R, or R at B) at diagonal neighbors (Malvar kernel, sum = 8):
                    //         -1.5
                    //       2       2
                    // -1.5      6      -1.5
                    //       2       2
                    //         -1.5
                    float opp = (
                        6.0f * center +
                        2.0f * (at(x - 1, y - 1) + at(x + 1, y - 1) + at(x - 1, y + 1) + at(x + 1, y + 1)) -
                        1.5f * (at(x - 2, y) + at(x + 2, y) + at(x, y - 2) + at(x, y + 2))
                    ) * 0.125f;

                    if (c == 0) {
                        r = center;
                        b = opp;
                    } else {
                        b = center;
                        r = opp;
                    }
                }

                outRow[x * 3 + 0] = std::max(0.0f, r);
                outRow[x * 3 + 1] = std::max(0.0f, g);
                outRow[x * 3 + 2] = std::max(0.0f, b);
            }
        }
    };

    int rowsPerThread = (height + numThreads - 1) / numThreads;
    for (int t = 0; t < numThreads; ++t) {
        int y0 = t * rowsPerThread;
        int y1 = std::min(height, y0 + rowsPerThread);
        if (y0 < y1) workers.emplace_back(workerFn, y0, y1);
    }
    for (auto& w : workers) w.join();
}

// Stage 7 + 8 + 9: White balance + Highlight desaturation + Cam-to-Linear-sRGB 3x3 transform
void applyWhiteBalanceAndColorMatrix(
    const float* demosaicedRgb,
    float* linearSrgbOut,
    int width,
    int height,
    const float wbGains[3],
    const float camToSrgb[9]
) {
    size_t total = static_cast<size_t>(width) * height;
    for (size_t i = 0; i < total; ++i) {
        float r0 = demosaicedRgb[i * 3 + 0];
        float g0 = demosaicedRgb[i * 3 + 1];
        float b0 = demosaicedRgb[i * 3 + 2];

        // Soft highlight recovery when sensor approaches saturation (>= 0.88)
        float maxRaw = std::max({r0, g0, b0});
        float r = r0 * wbGains[0];
        float g = g0 * wbGains[1];
        float b = b0 * wbGains[2];

        if (maxRaw > 0.88f) {
            float blend = clampf((maxRaw - 0.88f) / 0.12f, 0.0f, 1.0f);
            float lum = std::max({r, g, b});
            r = r * (1.0f - blend) + lum * blend;
            g = g * (1.0f - blend) + lum * blend;
            b = b * (1.0f - blend) + lum * blend;
        }

        float sr = camToSrgb[0] * r + camToSrgb[1] * g + camToSrgb[2] * b;
        float sg = camToSrgb[3] * r + camToSrgb[4] * g + camToSrgb[5] * b;
        float sb = camToSrgb[6] * r + camToSrgb[7] * g + camToSrgb[8] * b;

        linearSrgbOut[i * 3 + 0] = std::max(0.0f, sr);
        linearSrgbOut[i * 3 + 1] = std::max(0.0f, sg);
        linearSrgbOut[i * 3 + 2] = std::max(0.0f, sb);
    }
}

// Stage 10 + 11: Exposure gain + Shadow lift + Highlight compression + Filmic luminance tone curve
void applyToneMapping(
    float* linearSrgb,
    int width,
    int height,
    float exposureGain,
    float shadowLift,
    float highlightCompress
) {
    size_t total = static_cast<size_t>(width) * height;
    const float whitePoint = 1.65f + highlightCompress * 1.2f;
    const float whiteScale = 1.0f + 1.0f / whitePoint;

    for (size_t i = 0; i < total; ++i) {
        float r = linearSrgb[i * 3 + 0] * exposureGain;
        float g = linearSrgb[i * 3 + 1] * exposureGain;
        float b = linearSrgb[i * 3 + 2] * exposureGain;

        float y = 0.2126f * r + 0.7152f * g + 0.0722f * b;
        if (y > 1e-6f) {
            // Smooth shadow lift in dark tones (y < 0.25)
            float shadowWeight = std::exp(-y * 8.0f);
            float yLifted = y * (1.0f + shadowLift * 0.65f * shadowWeight);

            // Highlight compression shoulder
            float yMapped = (yLifted * (1.0f + yLifted / (whitePoint * whitePoint))) / (1.0f + yLifted);
            yMapped = clampf(yMapped * (whiteScale * 0.92f), 0.0f, 1.0f);

            float ratio = yMapped / y;
            r = clampf(r * ratio, 0.0f, 1.0f);
            g = clampf(g * ratio, 0.0f, 1.0f);
            b = clampf(b * ratio, 0.0f, 1.0f);
        } else {
            r = g = b = 0.0f;
        }

        linearSrgb[i * 3 + 0] = r;
        linearSrgb[i * 3 + 1] = g;
        linearSrgb[i * 3 + 2] = b;
    }
}

// Stage 12 + 13: Sensor-noise-profile-guided YCbCr chroma/luma bilateral NR + thresholded unsharp mask
void applyNoiseReductionAndSharpening(
    float* linearSrgb,
    int width,
    int height,
    float noiseSlope,
    float noiseOffset,
    float sharpenStrength
) {
    size_t total = static_cast<size_t>(width) * height;
    std::vector<float> Y(total), Cb(total), Cr(total);

    for (size_t i = 0; i < total; ++i) {
        float r = linearSrgb[i * 3 + 0];
        float g = linearSrgb[i * 3 + 1];
        float b = linearSrgb[i * 3 + 2];
        float y = 0.2126f * r + 0.7152f * g + 0.0722f * b;
        Y[i] = y;
        Cb[i] = (b - y) * 0.5389f;
        Cr[i] = (r - y) * 0.6350f;
    }

    // Estimate noise sigma from SensorNoiseProfile (S, O)
    float baseSigma = std::sqrt(std::max(1e-7f, noiseSlope * 0.15f + noiseOffset));
    float sigmaChroma = clampf(baseSigma * 3.8f, 0.012f, 0.14f);
    float sigmaLuma = clampf(baseSigma * 1.4f, 0.004f, 0.055f);
    float invTwoSigmaC2 = 1.0f / (2.0f * sigmaChroma * sigmaChroma);
    float invTwoSigmaY2 = 1.0f / (2.0f * sigmaLuma * sigmaLuma);

    std::vector<float> Yf(total), Cbf(total), Crf(total);

    // 5x5 Separable-approximated bilateral pass (2-pixel radius) on Y, Cb, Cr
    for (int y = 0; y < height; ++y) {
        for (int x = 0; x < width; ++x) {
            size_t idx = static_cast<size_t>(y) * width + x;
            float yc = Y[idx];
            float cbc = Cb[idx];
            float crc = Cr[idx];

            float sumW_Y = 1.0f, accY = yc;
            float sumW_C = 1.0f, accCb = cbc, accCr = crc;

            for (int dy = -2; dy <= 2; ++dy) {
                int ny = reflectCoord(y + dy, height);
                for (int dx = -2; dx <= 2; ++dx) {
                    if (dx == 0 && dy == 0) continue;
                    int nx = reflectCoord(x + dx, width);
                    size_t nIdx = static_cast<size_t>(ny) * width + nx;

                    float dyVal = Y[nIdx] - yc;
                    float dcb = Cb[nIdx] - cbc;
                    float dcr = Cr[nIdx] - crc;

                    float spatialW = (std::abs(dx) + std::abs(dy) <= 2) ? 0.75f : 0.35f;
                    float wY = spatialW * std::exp(-(dyVal * dyVal) * invTwoSigmaY2);
                    float wC = spatialW * std::exp(-(dyVal * dyVal + dcb * dcb + dcr * dcr) * invTwoSigmaC2);

                    accY += Y[nIdx] * wY;
                    sumW_Y += wY;

                    accCb += Cb[nIdx] * wC;
                    accCr += Cr[nIdx] * wC;
                    sumW_C += wC;
                }
            }

            Yf[idx] = accY / sumW_Y;
            Cbf[idx] = accCb / sumW_C;
            Crf[idx] = accCr / sumW_C;
        }
    }

    // Detail-preserving thresholded unsharp mask on luma Yf
    float edgeThreshold = sigmaLuma * 1.6f;
    float effectiveSharpen = sharpenStrength * clampf(1.0f - baseSigma * 8.0f, 0.25f, 1.0f);

    for (int y = 0; y < height; ++y) {
        for (int x = 0; x < width; ++x) {
            size_t idx = static_cast<size_t>(y) * width + x;
            int xm = reflectCoord(x - 1, width);
            int xp = reflectCoord(x + 1, width);
            int ym = reflectCoord(y - 1, height);
            int yp = reflectCoord(y + 1, height);

            float blur = 0.25f * (
                Yf[static_cast<size_t>(ym) * width + x] +
                Yf[static_cast<size_t>(yp) * width + x] +
                Yf[static_cast<size_t>(y) * width + xm] +
                Yf[static_cast<size_t>(y) * width + xp]
            );
            float detail = Yf[idx] - blur;
            float absD = std::abs(detail);
            float sharpDelta = 0.0f;
            if (absD > edgeThreshold) {
                float mask = clampf((absD - edgeThreshold) / (edgeThreshold * 2.0f), 0.0f, 1.0f);
                sharpDelta = detail * effectiveSharpen * mask;
            }

            float yFinal = clampf(Yf[idx] + sharpDelta, 0.0f, 1.0f);
            float cb = Cbf[idx];
            float cr = Crf[idx];

            float r = yFinal + cr / 0.6350f;
            float b = yFinal + cb / 0.5389f;
            float g = (yFinal - 0.2126f * r - 0.0722f * b) / 0.7152f;

            linearSrgb[idx * 3 + 0] = clampf(r, 0.0f, 1.0f);
            linearSrgb[idx * 3 + 1] = clampf(g, 0.0f, 1.0f);
            linearSrgb[idx * 3 + 2] = clampf(b, 0.0f, 1.0f);
        }
    }
}

void writeLinearRgbToBitmap(
    JNIEnv* env,
    jobject bitmap,
    const float* linearRgb,
    int width,
    int height
) {
    AndroidBitmapInfo info;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS) {
        LOGE("AndroidBitmap_getInfo failed");
        return;
    }
    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS || !pixels) {
        LOGE("AndroidBitmap_lockPixels failed");
        return;
    }

    for (int y = 0; y < height; ++y) {
        auto* dstRow = reinterpret_cast<uint32_t*>(reinterpret_cast<uint8_t*>(pixels) + y * info.stride);
        const float* srcRow = linearRgb + static_cast<size_t>(y) * width * 3;
        for (int x = 0; x < width; ++x) {
            uint8_t r = toSrgbByte(srcRow[x * 3 + 0]);
            uint8_t g = toSrgbByte(srcRow[x * 3 + 1]);
            uint8_t b = toSrgbByte(srcRow[x * 3 + 2]);
            // Android ARGB_8888 in little-endian memory is R, G, B, A bytes
            dstRow[x] = (0xFFu << 24) | (static_cast<uint32_t>(b) << 16) |
                        (static_cast<uint32_t>(g) << 8) | static_cast<uint32_t>(r);
        }
    }

    AndroidBitmap_unlockPixels(env, bitmap);
}

} // namespace

extern "C" {

/**
 * Extracts a 16-bit Bayer buffer from a direct ByteBuffer respecting rowStride and pixelStride,
 * returning a native heap pointer (jlong) to uint16_t[width * height].
 */
JNIEXPORT jlong JNICALL
Java_com_oneshot_camera_phase2_raw_NativeRawEngine_nativeExtractBayerFromBuffer(
    JNIEnv* env,
    jobject /* thiz */,
    jobject byteBuffer,
    jint width,
    jint height,
    jint rowStrideBytes,
    jint pixelStrideBytes
) {
    auto* src = static_cast<const uint8_t*>(env->GetDirectBufferAddress(byteBuffer));
    jlong cap = env->GetDirectBufferCapacity(byteBuffer);
    if (!src || cap <= 0 || width <= 0 || height <= 0) {
        return 0L;
    }

    size_t totalPixels = static_cast<size_t>(width) * static_cast<size_t>(height);
    auto* dst = new (std::nothrow) uint16_t[totalPixels];
    if (!dst) return 0L;

    int pStride = (pixelStrideBytes >= 2) ? pixelStrideBytes : 2;
    for (int y = 0; y < height; ++y) {
        size_t rowOffset = static_cast<size_t>(y) * static_cast<size_t>(rowStrideBytes);
        if (rowOffset + static_cast<size_t>(width - 1) * pStride + 2 > static_cast<size_t>(cap)) {
            break;
        }
        const uint8_t* rowPtr = src + rowOffset;
        uint16_t* dstRow = dst + static_cast<size_t>(y) * width;
        if (pStride == 2) {
            std::memcpy(dstRow, rowPtr, static_cast<size_t>(width) * sizeof(uint16_t));
        } else {
            for (int x = 0; x < width; ++x) {
                dstRow[x] = *reinterpret_cast<const uint16_t*>(rowPtr + x * pStride);
            }
        }
    }
    return reinterpret_cast<jlong>(dst);
}

JNIEXPORT void JNICALL
Java_com_oneshot_camera_phase2_raw_NativeRawEngine_nativeReleaseBayerBuffer(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    if (handle != 0L) {
        auto* ptr = reinterpret_cast<uint16_t*>(handle);
        delete[] ptr;
    }
}

/**
 * Processes a native uint16_t Bayer buffer through all 15 stages and renders:
 * - stage1Bitmap: Basic Demosaiced (sRGB gamma only, no WB/color matrix/NR)
 * - stage2Bitmap: Color-Corrected (WB + ForwardMatrix D50->D65->sRGB, before tone/NR/sharpen)
 * - stage3Bitmap: Final Processed (Tone mapping + Shadow/Highlight + Noise-profile NR + Sharpen)
 */
JNIEXPORT jboolean JNICALL
Java_com_oneshot_camera_phase2_raw_NativeRawEngine_nativeProcessSingleRaw(
    JNIEnv* env,
    jobject /* thiz */,
    jlong bayerHandle,
    jint width,
    jint height,
    jint cfaPattern,
    jfloatArray blackLevelArr,
    jfloat whiteLevel,
    jfloatArray wbGainsArr,
    jfloatArray camToSrgbArr,
    jfloat exposureGain,
    jfloat shadowLift,
    jfloat highlightCompress,
    jfloat noiseSlope,
    jfloat noiseOffset,
    jfloat sharpenStrength,
    jobject stage1Bitmap,
    jobject stage2Bitmap,
    jobject stage3Bitmap
) {
    if (bayerHandle == 0L || width <= 4 || height <= 4) return JNI_FALSE;
    const auto* rawPtr = reinterpret_cast<const uint16_t*>(bayerHandle);

    float blackLevel[4] = {64.0f, 64.0f, 64.0f, 64.0f};
    float wbGains[3] = {1.0f, 1.0f, 1.0f};
    float camToSrgb[9] = {1,0,0, 0,1,0, 0,0,1};

    if (blackLevelArr && env->GetArrayLength(blackLevelArr) >= 4) {
        env->GetFloatArrayRegion(blackLevelArr, 0, 4, blackLevel);
    }
    if (wbGainsArr && env->GetArrayLength(wbGainsArr) >= 3) {
        env->GetFloatArrayRegion(wbGainsArr, 0, 3, wbGains);
    }
    if (camToSrgbArr && env->GetArrayLength(camToSrgbArr) >= 9) {
        env->GetFloatArrayRegion(camToSrgbArr, 0, 9, camToSrgb);
    }

    size_t totalPixels = static_cast<size_t>(width) * height;
    std::vector<float> normBayer(totalPixels);
    normalizeBayerPlane(rawPtr, normBayer.data(), width, height, blackLevel, whiteLevel);

    std::vector<float> demosaicedRgb(totalPixels * 3);
    demosaicMalvar(normBayer.data(), demosaicedRgb.data(), width, height, cfaPattern);
    normBayer.clear();
    normBayer.shrink_to_fit();

    if (stage1Bitmap != nullptr) {
        writeLinearRgbToBitmap(env, stage1Bitmap, demosaicedRgb.data(), width, height);
    }

    std::vector<float> workRgb(totalPixels * 3);
    applyWhiteBalanceAndColorMatrix(demosaicedRgb.data(), workRgb.data(), width, height, wbGains, camToSrgb);
    demosaicedRgb.clear();
    demosaicedRgb.shrink_to_fit();

    if (stage2Bitmap != nullptr) {
        writeLinearRgbToBitmap(env, stage2Bitmap, workRgb.data(), width, height);
    }

    applyToneMapping(workRgb.data(), width, height, exposureGain, shadowLift, highlightCompress);
    applyNoiseReductionAndSharpening(workRgb.data(), width, height, noiseSlope, noiseOffset, sharpenStrength);

    if (stage3Bitmap != nullptr) {
        writeLinearRgbToBitmap(env, stage3Bitmap, workRgb.data(), width, height);
    }

    return JNI_TRUE;
}

/**
 * Multi-Frame RAW Burst Alignment & Temporal Noise Reduction Prototype:
 * - Selects sharpest reference frame.
 * - Computes half-res green tile SAD registration (64x64 half-res tiles, +-20 px search).
 * - Rejects frames with excessive global motion and rejects tiles with local motion (ghosting protection).
 * - Merges accepted aligned Bayer pixels into a new native uint16_t Bayer buffer.
 * - Writes diagnostics into outStats[0..3]:
 *   [0] = referenceFrameIndex, [1] = acceptedFramesCount, [2] = acceptedTilesPercent, [3] = avgGlobalShiftPx
 */
JNIEXPORT jlong JNICALL
Java_com_oneshot_camera_phase2_raw_NativeRawEngine_nativeAlignAndMergeBayerBurst(
    JNIEnv* env,
    jobject /* thiz */,
    jlongArray handlesArr,
    jint width,
    jint height,
    jint cfaPattern,
    jfloat noiseFloorAdu,
    jfloatArray outStatsArr
) {
    if (!handlesArr || width <= 64 || height <= 64) return 0L;
    jsize count = env->GetArrayLength(handlesArr);
    if (count < 2) return 0L;

    std::vector<jlong> handles(count);
    env->GetLongArrayRegion(handlesArr, 0, count, handles.data());
    std::vector<const uint16_t*> frames(count, nullptr);
    for (int i = 0; i < count; ++i) {
        frames[i] = reinterpret_cast<const uint16_t*>(handles[i]);
        if (!frames[i]) return 0L;
    }

    // 1. Build half-resolution green luminance maps (hw x hh)
    int hw = width / 2;
    int hh = height / 2;
    size_t halfPixels = static_cast<size_t>(hw) * hh;
    std::vector<std::vector<float>> halfGreen(count, std::vector<float>(halfPixels, 0.0f));

    for (int f = 0; f < count; ++f) {
        const uint16_t* raw = frames[f];
        float* hg = halfGreen[f].data();
        for (int hy = 0; hy < hh; ++hy) {
            int y0 = hy * 2;
            for (int hx = 0; hx < hw; ++hx) {
                int x0 = hx * 2;
                float gSum = 0.0f;
                int gCnt = 0;
                for (int dy = 0; dy < 2; ++dy) {
                    for (int dx = 0; dx < 2; ++dx) {
                        if (bayerColorAt(x0 + dx, y0 + dy, cfaPattern) == 1) {
                            gSum += static_cast<float>(raw[static_cast<size_t>(y0 + dy) * width + (x0 + dx)]);
                            gCnt++;
                        }
                    }
                }
                hg[static_cast<size_t>(hy) * hw + hx] = (gCnt > 0) ? (gSum / gCnt) : 0.0f;
            }
        }
    }

    // 2. Select sharpest frame as reference using center gradient energy
    int refIdx = 0;
    double bestSharpness = -1.0;
    for (int f = 0; f < count; ++f) {
        const float* hg = halfGreen[f].data();
        double sharp = 0.0;
        for (int hy = hh / 4; hy < (3 * hh) / 4; hy += 2) {
            for (int hx = hw / 4; hx < (3 * hw) / 4; hx += 2) {
                float dx = hg[hy * hw + hx + 1] - hg[hy * hw + hx];
                float dy = hg[(hy + 1) * hw + hx] - hg[hy * hw + hx];
                sharp += static_cast<double>(dx * dx + dy * dy);
            }
        }
        if (sharp > bestSharpness) {
            bestSharpness = sharp;
            refIdx = f;
        }
    }

    // 3. Tile grid in half-res space (tile = 64x64 half-res => 128x128 full-res)
    const int tileSize = 64;
    const int searchRad = 20; // +-20 half-res px = +-40 full-res px
    int tilesX = (hw + tileSize - 1) / tileSize;
    int tilesY = (hh + tileSize - 1) / tileSize;
    int totalTiles = tilesX * tilesY;

    // Store full-res shift (dxFull, dyFull) and acceptance flag per frame per tile
    struct TileMotion {
        int dxFull;
        int dyFull;
        bool accepted;
    };
    std::vector<std::vector<TileMotion>> motionGrid(count, std::vector<TileMotion>(totalTiles, {0, 0, false}));
    for (int t = 0; t < totalTiles; ++t) {
        motionGrid[refIdx][t] = {0, 0, true};
    }

    const float* refHg = halfGreen[refIdx].data();
    float madRejectThresh = std::max(14.0f, noiseFloorAdu * 2.8f);
    int acceptedFrames = 1;
    double totalShiftAccum = 0.0;
    int shiftSamples = 0;

    for (int f = 0; f < count; ++f) {
        if (f == refIdx) continue;
        const float* movHg = halfGreen[f].data();

        // First estimate coarse global shift using central 4 tiles
        int bestGlobalDx = 0, bestGlobalDy = 0;
        double bestGlobalSad = 1e30;
        int cx0 = hw / 2 - 64;
        int cy0 = hh / 2 - 64;
        for (int dy = -searchRad; dy <= searchRad; dy += 2) {
            for (int dx = -searchRad; dx <= searchRad; dx += 2) {
                double sad = 0.0;
                int samples = 0;
                for (int y = cy0; y < cy0 + 128; y += 2) {
                    int my = y + dy;
                    if (my < 0 || my >= hh) continue;
                    for (int x = cx0; x < cx0 + 128; x += 2) {
                        int mx = x + dx;
                        if (mx < 0 || mx >= hw) continue;
                        sad += std::abs(refHg[y * hw + x] - movHg[my * hw + mx]);
                        samples++;
                    }
                }
                if (samples > 100) {
                    double mad = sad / samples;
                    if (mad < bestGlobalSad) {
                        bestGlobalSad = mad;
                        bestGlobalDx = dx;
                        bestGlobalDy = dy;
                    }
                }
            }
        }

        // Reject entire frame if global motion exceeds search window or global MAD is huge
        double globalShiftFull = std::hypot(bestGlobalDx * 2.0, bestGlobalDy * 2.0);
        if (globalShiftFull > 36.0 || bestGlobalSad > madRejectThresh * 1.6) {
            LOGI("Frame %d rejected globally (shift=%.1f px, mad=%.1f)", f, globalShiftFull, bestGlobalSad);
            continue;
        }

        int frameAcceptedTiles = 0;
        for (int ty = 0; ty < tilesY; ++ty) {
            for (int tx = 0; tx < tilesX; ++tx) {
                int tIdx = ty * tilesX + tx;
                int xStart = tx * tileSize;
                int yStart = ty * tileSize;
                int xEnd = std::min(hw, xStart + tileSize);
                int yEnd = std::min(hh, yStart + tileSize);

                int bestDx = bestGlobalDx;
                int bestDy = bestGlobalDy;
                double bestMad = 1e30;

                // Fine search +-4 half-res px around global shift
                for (int dy = bestGlobalDy - 4; dy <= bestGlobalDy + 4; ++dy) {
                    for (int dx = bestGlobalDx - 4; dx <= bestGlobalDx + 4; ++dx) {
                        double sad = 0.0;
                        int cnt = 0;
                        for (int y = yStart; y < yEnd; y += 2) {
                            int my = y + dy;
                            if (my < 0 || my >= hh) continue;
                            for (int x = xStart; x < xEnd; x += 2) {
                                int mx = x + dx;
                                if (mx < 0 || mx >= hw) continue;
                                sad += std::abs(refHg[y * hw + x] - movHg[my * hw + mx]);
                                cnt++;
                            }
                        }
                        if (cnt > 32) {
                            double mad = sad / cnt;
                            if (mad < bestMad) {
                                bestMad = mad;
                                bestDx = dx;
                                bestDy = dy;
                            }
                        }
                    }
                }

                // Movement & ghosting check per tile
                if (bestMad <= madRejectThresh) {
                    motionGrid[f][tIdx] = {bestDx * 2, bestDy * 2, true};
                    frameAcceptedTiles++;
                    totalShiftAccum += std::hypot(bestDx * 2.0, bestDy * 2.0);
                    shiftSamples++;
                }
            }
        }

        if (frameAcceptedTiles > totalTiles / 4) {
            acceptedFrames++;
        } else {
            // Reject entire frame if <25% tiles matched
            for (int t = 0; t < totalTiles; ++t) motionGrid[f][t].accepted = false;
        }
    }

    // 4. Temporal Bayer Averaging with exact CFA phase preservation
    size_t totalPixels = static_cast<size_t>(width) * height;
    auto* mergedOut = new (std::nothrow) uint16_t[totalPixels];
    if (!mergedOut) return 0L;

    const uint16_t* refRaw = frames[refIdx];
    int totalAcceptedTileSlots = 0;
    int totalPossibleTileSlots = (count - 1) * totalTiles;

    for (int f = 0; f < count; ++f) {
        if (f == refIdx) continue;
        for (int t = 0; t < totalTiles; ++t) {
            if (motionGrid[f][t].accepted) totalAcceptedTileSlots++;
        }
    }

    for (int y = 0; y < height; ++y) {
        int ty = std::min(tilesY - 1, (y / 2) / tileSize);
        for (int x = 0; x < width; ++x) {
            int tx = std::min(tilesX - 1, (x / 2) / tileSize);
            int tIdx = ty * tilesX + tx;
            size_t idx = static_cast<size_t>(y) * width + x;

            uint32_t sum = refRaw[idx];
            uint32_t weight = 1;

            for (int f = 0; f < count; ++f) {
                if (f == refIdx) continue;
                const TileMotion& tm = motionGrid[f][tIdx];
                if (!tm.accepted) continue;

                // Ensure even shift so Bayer CFA phase (R, Gr, Gb, B) matches 100%
                int sx = x + (tm.dxFull & ~1);
                int sy = y + (tm.dyFull & ~1);
                if (sx >= 0 && sx < width && sy >= 0 && sy < height) {
                    sum += frames[f][static_cast<size_t>(sy) * width + sx];
                    weight++;
                }
            }
            mergedOut[idx] = static_cast<uint16_t>((sum + weight / 2) / weight);
        }
    }

    if (outStatsArr && env->GetArrayLength(outStatsArr) >= 4) {
        float stats[4] = {
            static_cast<float>(refIdx),
            static_cast<float>(acceptedFrames),
            (totalPossibleTileSlots > 0)
                ? (100.0f * static_cast<float>(totalAcceptedTileSlots) / totalPossibleTileSlots)
                : 100.0f,
            (shiftSamples > 0) ? static_cast<float>(totalShiftAccum / shiftSamples) : 0.0f
        };
        env->SetFloatArrayRegion(outStatsArr, 0, 4, stats);
    }

    return reinterpret_cast<jlong>(mergedOut);
}

/**
 * Computes image quality metrics directly on an ARGB_8888 Bitmap:
 * [0] = meanLuma (0..255), [1] = shadowClipPct, [2] = highlightClipPct,
 * [3] = centerAcutance (edge sharpness), [4] = flatPatchNoiseStdDev
 */
JNIEXPORT jfloatArray JNICALL
Java_com_oneshot_camera_phase2_raw_NativeRawEngine_nativeMeasureBitmapMetrics(
    JNIEnv* env,
    jobject /* thiz */,
    jobject bitmap
) {
    jfloatArray res = env->NewFloatArray(5);
    float metrics[5] = {0, 0, 0, 0, 0};

    AndroidBitmapInfo info;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS) {
        env->SetFloatArrayRegion(res, 0, 5, metrics);
        return res;
    }
    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS || !pixels) {
        env->SetFloatArrayRegion(res, 0, 5, metrics);
        return res;
    }

    int w = static_cast<int>(info.width);
    int h = static_cast<int>(info.height);
    double sumLuma = 0.0;
    long totalSamples = 0;
    long shadowClip = 0;
    long highlightClip = 0;

    auto lumaAt = [&](int x, int y) -> float {
        const auto* row = reinterpret_cast<const uint32_t*>(reinterpret_cast<const uint8_t*>(pixels) + y * info.stride);
        uint32_t p = row[x];
        float r = static_cast<float>(p & 0xFFu);
        float g = static_cast<float>((p >> 8) & 0xFFu);
        float b = static_cast<float>((p >> 16) & 0xFFu);
        return 0.2126f * r + 0.7152f * g + 0.0722f * b;
    };

    for (int y = 0; y < h; y += 2) {
        for (int x = 0; x < w; x += 2) {
            float l = lumaAt(x, y);
            sumLuma += l;
            if (l <= 3.0f) shadowClip++;
            if (l >= 252.0f) highlightClip++;
            totalSamples++;
        }
    }

    // Center acutance (Tenengrad gradient magnitude)
    double gradSum = 0.0;
    long gradCnt = 0;
    for (int y = h / 4; y < (3 * h) / 4 - 1; y += 2) {
        for (int x = w / 4; x < (3 * w) / 4 - 1; x += 2) {
            float dx = lumaAt(x + 1, y) - lumaAt(x, y);
            float dy = lumaAt(x, y + 1) - lumaAt(x, y);
            gradSum += std::sqrt(dx * dx + dy * dy);
            gradCnt++;
        }
    }

    // Minimum 8x8 patch standard deviation as smooth-region noise estimator
    double minPatchStd = 999.0;
    for (int y = h / 4; y < (3 * h) / 4 - 8; y += 32) {
        for (int x = w / 4; x < (3 * w) / 4 - 8; x += 32) {
            double pSum = 0.0, pSq = 0.0;
            for (int dy = 0; dy < 8; ++dy) {
                for (int dx = 0; dx < 8; ++dx) {
                    double v = lumaAt(x + dx, y + dy);
                    pSum += v;
                    pSq += v * v;
                }
            }
            double mean = pSum / 64.0;
            double var = std::max(0.0, (pSq / 64.0) - mean * mean);
            double stdDev = std::sqrt(var);
            if (mean > 15.0 && mean < 240.0 && stdDev < minPatchStd) {
                minPatchStd = stdDev;
            }
        }
    }

    AndroidBitmap_unlockPixels(env, bitmap);

    if (totalSamples > 0) {
        metrics[0] = static_cast<float>(sumLuma / totalSamples);
        metrics[1] = static_cast<float>(100.0 * shadowClip / totalSamples);
        metrics[2] = static_cast<float>(100.0 * highlightClip / totalSamples);
    }
    if (gradCnt > 0) {
        metrics[3] = static_cast<float>(gradSum / gradCnt);
    }
    metrics[4] = (minPatchStd < 900.0) ? static_cast<float>(minPatchStd) : 0.0f;

    env->SetFloatArrayRegion(res, 0, 5, metrics);
    return res;
}

} // extern "C"
