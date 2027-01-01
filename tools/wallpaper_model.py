# SPDX-License-Identifier: GPL-3.0-only
"""Train a small contour autoencoder from synthetic profiles, offline.

Only the decoder is embedded. Latent interpolation at runtime creates new
continuous profiles for mountain silhouettes, concentric shapes and waves.
No phone, wallpaper or user data is used for training.
"""
import numpy as np


def train():
    rng = np.random.default_rng(82)
    # A mix of overlapping ridges at different scales, periodic at the seam.
    x = np.arange(64) / 64
    data = np.zeros((4096, 64))
    for k in range(1, 10):
        phase = rng.random((len(data), 1))
        data += np.sin((x * k + phase) * 2 * np.pi) * rng.normal(size=phase.shape) / k**1.2
    data = np.tanh(data * 0.85)
    dims = [64, 24, 8, 24, 64]
    weights = [rng.normal(size=(i + 1, j)) / np.sqrt(i) for i, j in zip(dims, dims[1:])]
    m = [np.zeros_like(w) for w in weights]
    v = [np.zeros_like(w) for w in weights]
    for step in range(1, 2001):
        batch = data[rng.integers(len(data), size=64)]
        signals = []
        a = batch
        for w in weights:
            signals.append(np.c_[a, np.ones(len(batch))])
            a = np.tanh(signals[-1] @ w)
        error = a - batch
        for i in reversed(range(len(weights))):
            delta = error * (1 - a*a)
            grad = signals[i].T @ delta / len(batch)
            error = delta @ weights[i][:-1].T
            a = signals[i][:, :-1]
            m[i] = .9 * m[i] + .1 * grad
            v[i] = .999 * v[i] + .001 * grad * grad
            weights[i] -= .003 * (m[i] / (1 - .9**step)) / (np.sqrt(v[i] / (1 - .999**step)) + 1e-8)
    encoded = data
    for w in weights[:2]:
        encoded = np.tanh(encoded @ w[:-1] + w[-1])
    output = encoded
    for w in weights[2:]:
        output = np.tanh(output @ w[:-1] + w[-1])
    loss = np.mean((output-data)**2)
    if not np.isfinite(loss) or loss > .04:
        raise RuntimeError(f"Contour reconstruction failed ({loss})")
    return encoded[:96], *weights[2:]


if __name__ == "__main__":
    for name, matrix in zip(("codes", "hidden", "profile"), train()):
        # Output-major order for the native decoder.
        if name != "codes":
            matrix = matrix.T
        print(f"static const float {name}[{len(matrix)}][{matrix.shape[1]}] = {{")
        for row in matrix:
            print("    {" + ",".join(f"{x:.8e}f" for x in row) + "},")
        print("};")
