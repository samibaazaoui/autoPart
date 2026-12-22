"""Aspect-ratio-preserving letterbox + validity mask of patches that contain real image content."""
import numpy as np
from PIL import Image

PATCH = 14  # DINOv2 patch size


def layout(w: int, h: int, size: int) -> tuple[int, int, int, int]:
    """Returns (offset_x, offset_y, new_w, new_h) of the content inside the padded square."""
    scale = size / max(w, h)
    nw, nh = max(1, round(w * scale)), max(1, round(h * scale))
    return (size - nw) // 2, (size - nh) // 2, nw, nh


def letterbox(img: Image.Image, size: int, fill: tuple) -> tuple[Image.Image, np.ndarray]:
    """Resize keeping the ratio, pad to a square.

    Returns the padded image and a flat bool mask [grid*grid]: True where >= 50% of the
    patch is real content (padding patches must not take part in matching).
    """
    ox, oy, nw, nh = layout(*img.size, size)
    canvas = Image.new("RGB", (size, size), fill)
    canvas.paste(img.resize((nw, nh), Image.BICUBIC), (ox, oy))

    grid = size // PATCH
    cover = np.zeros((size, size), dtype=np.float32)
    cover[oy:oy + nh, ox:ox + nw] = 1.0
    mask = cover.reshape(grid, PATCH, grid, PATCH).mean(axis=(1, 3)) >= 0.5
    mask = mask.reshape(-1)
    if not mask.any():              # extremely thin image: fall back to all patches
        mask[:] = True
    return canvas, mask