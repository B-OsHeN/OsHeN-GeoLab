//! OsHeN GeoLab spectral core (pure Rust, no external crates).
//! Exposes a C ABI consumed by the Android JNI bridge (gdalbridge.cpp).
//! All pointers are caller-owned; functions return 0 on success, non-zero on bad input.

use std::slice;

/// Spectral Angle Mapper.
/// `spectrum`: n floats; `library`: nlib * n row-major; `out_angles`: nlib floats (degrees).
#[no_mangle]
pub unsafe extern "C" fn gl_sam_match(
    spectrum: *const f32,
    n: i32,
    library: *const f32,
    nlib: i32,
    out_angles: *mut f32,
) -> i32 {
    if spectrum.is_null() || library.is_null() || out_angles.is_null() || n <= 0 || nlib <= 0 {
        return 1;
    }
    let n = n as usize;
    let nlib = nlib as usize;
    let s = slice::from_raw_parts(spectrum, n);
    let lib = slice::from_raw_parts(library, n * nlib);
    let out = slice::from_raw_parts_mut(out_angles, nlib);
    let mut sn = 0.0f64;
    for &v in s {
        let v = v as f64;
        sn += v * v;
    }
    if sn <= 0.0 {
        for o in out.iter_mut() {
            *o = 90.0;
        }
        return 0;
    }
    let sn = sn.sqrt();
    for i in 0..nlib {
        let row = &lib[i * n..(i + 1) * n];
        let mut dot = 0.0f64;
        let mut rn = 0.0f64;
        for j in 0..n {
            let r = row[j] as f64;
            let q = s[j] as f64;
            dot += r * q;
            rn += r * r;
        }
        if rn <= 0.0 {
            out[i] = 90.0;
            continue;
        }
        let cos = (dot / (sn * rn.sqrt())).clamp(-1.0, 1.0);
        out[i] = cos.acos().to_degrees() as f32;
    }
    0
}

/// Continuum removal: divides each sample by the upper convex hull of the spectrum.
/// `wl` (strictly increasing) and `spec` have n samples; `out` receives n ratios.
#[no_mangle]
pub unsafe extern "C" fn gl_continuum_removed(
    wl: *const f32,
    spec: *const f32,
    n: i32,
    out: *mut f32,
) -> i32 {
    if wl.is_null() || spec.is_null() || out.is_null() || n <= 0 {
        return 1;
    }
    let n = n as usize;
    let x = slice::from_raw_parts(wl, n);
    let y = slice::from_raw_parts(spec, n);
    let o = slice::from_raw_parts_mut(out, n);
    if n < 3 {
        for i in 0..n {
            o[i] = 1.0;
        }
        return 0;
    }
    // Upper hull (monotone chain on x already sorted).
    let mut hull: Vec<usize> = Vec::with_capacity(n);
    for i in 0..n {
        while hull.len() >= 2 {
            let a = hull[hull.len() - 2];
            let b = hull[hull.len() - 1];
            // cross product (b-a) x (i-b): keep upper hull => pop while slope not decreasing
            let cross = (x[b] - x[a]) * (y[i] - y[b]) - (y[b] - y[a]) * (x[i] - x[b]);
            if cross >= 0.0 {
                hull.pop();
            } else {
                break;
            }
        }
        hull.push(i);
    }
    let mut seg = 0usize;
    for i in 0..n {
        while seg + 1 < hull.len() && hull[seg + 1] < i {
            seg += 1;
        }
        let a = hull[seg];
        let b = if seg + 1 < hull.len() { hull[seg + 1] } else { a };
        let hull_y = if b == a || x[b] == x[a] {
            y[a]
        } else {
            let t = (x[i] - x[a]) / (x[b] - x[a]);
            y[a] + t * (y[b] - y[a])
        };
        o[i] = if hull_y.abs() > 1e-12 { y[i] / hull_y } else { 1.0 };
    }
    0
}

/// PCA on a mean-centred matrix `data` (npix x nbands, row-major).
/// `out_scores`: npix * ncomp (row-major); `out_loadings`: ncomp * nbands;
/// `out_eig`: ncomp eigenvalues (descending). Uses Jacobi eigen-decomposition of the
/// covariance matrix (nbands <= 256 supported).
#[no_mangle]
pub unsafe extern "C" fn gl_pca(
    data: *const f32,
    npix: i32,
    nbands: i32,
    ncomp: i32,
    out_scores: *mut f32,
    out_loadings: *mut f32,
    out_eig: *mut f32,
) -> i32 {
    if data.is_null()
        || out_scores.is_null()
        || out_loadings.is_null()
        || out_eig.is_null()
        || npix <= 1
        || nbands <= 0
        || ncomp <= 0
        || ncomp > nbands
        || nbands > 256
    {
        return 1;
    }
    let (np, nb, nc) = (npix as usize, nbands as usize, ncomp as usize);
    let d = slice::from_raw_parts(data, np * nb);
    let mut mean = vec![0.0f64; nb];
    for p in 0..np {
        for b in 0..nb {
            mean[b] += d[p * nb + b] as f64;
        }
    }
    for m in mean.iter_mut() {
        *m /= np as f64;
    }
    // covariance (symmetric, nb x nb)
    let mut cov = vec![0.0f64; nb * nb];
    let mut row = vec![0.0f64; nb];
    for p in 0..np {
        for b in 0..nb {
            row[b] = d[p * nb + b] as f64 - mean[b];
        }
        for i in 0..nb {
            let ri = row[i];
            for j in i..nb {
                cov[i * nb + j] += ri * row[j];
            }
        }
    }
    let denom = (np as f64 - 1.0).max(1.0);
    for i in 0..nb {
        for j in i..nb {
            let v = cov[i * nb + j] / denom;
            cov[i * nb + j] = v;
            cov[j * nb + i] = v;
        }
    }
    // Jacobi rotations
    let mut v = vec![0.0f64; nb * nb];
    for i in 0..nb {
        v[i * nb + i] = 1.0;
    }
    for _sweep in 0..60 {
        let mut off = 0.0f64;
        for i in 0..nb {
            for j in i + 1..nb {
                off += cov[i * nb + j].abs();
            }
        }
        if off < 1e-14 {
            break;
        }
        for p in 0..nb {
            for q in p + 1..nb {
                let apq = cov[p * nb + q];
                if apq.abs() < 1e-18 {
                    continue;
                }
                let app = cov[p * nb + p];
                let aqq = cov[q * nb + q];
                let theta = 0.5 * (aqq - app) / apq;
                let t = theta.signum() / (theta.abs() + (theta * theta + 1.0).sqrt());
                let c = 1.0 / (t * t + 1.0).sqrt();
                let s = t * c;
                for k in 0..nb {
                    let akp = cov[k * nb + p];
                    let akq = cov[k * nb + q];
                    cov[k * nb + p] = c * akp - s * akq;
                    cov[k * nb + q] = s * akp + c * akq;
                }
                for k in 0..nb {
                    let apk = cov[p * nb + k];
                    let aqk = cov[q * nb + k];
                    cov[p * nb + k] = c * apk - s * aqk;
                    cov[q * nb + k] = s * apk + c * aqk;
                }
                for k in 0..nb {
                    let vkp = v[k * nb + p];
                    let vkq = v[k * nb + q];
                    v[k * nb + p] = c * vkp - s * vkq;
                    v[k * nb + q] = s * vkp + c * vkq;
                }
            }
        }
    }
    let mut order: Vec<usize> = (0..nb).collect();
    order.sort_by(|&a, &b| cov[b * nb + b].partial_cmp(&cov[a * nb + a]).unwrap_or(std::cmp::Ordering::Equal));
    let eig = slice::from_raw_parts_mut(out_eig, nc);
    let load = slice::from_raw_parts_mut(out_loadings, nc * nb);
    for c in 0..nc {
        let idx = order[c];
        eig[c] = cov[idx * nb + idx].max(0.0) as f32;
        for b in 0..nb {
            load[c * nb + b] = v[b * nb + idx] as f32;
        }
    }
    let scores = slice::from_raw_parts_mut(out_scores, np * nc);
    for p in 0..np {
        for c in 0..nc {
            let mut acc = 0.0f64;
            for b in 0..nb {
                acc += (d[p * nb + b] as f64 - mean[b]) * load[c * nb + b] as f64;
            }
            scores[p * nc + c] = acc as f32;
        }
    }
    0
}
