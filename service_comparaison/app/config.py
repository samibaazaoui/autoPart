import os
from dataclasses import dataclass


def _env(name: str, default: str) -> str:
    return os.getenv(name, default)


@dataclass(frozen=True)
class Settings:
    # --- model (CPU, single backbone) ---
    dino_model: str = _env("DINO_MODEL", "facebook/dinov2-small")
    dino_size: int = int(_env("DINO_SIZE", "336"))        # multiple of 14 -> 24x24 patch grid
    pad_color: tuple = (255, 255, 255)                    # letterbox padding colour
    cpu_threads: int = int(_env("CPU_THREADS", "4"))
    batch_size: int = int(_env("BATCH_SIZE", "8"))
    max_concurrent: int = int(_env("MAX_CONCURRENT", "1"))  # simultaneous CPU inferences

    # --- score fusion (sum = 1.0) -- PROVISIONAL, calibrate on labelled pairs ---
    w_global: float = 0.35
    w_chamfer: float = 0.45
    w_aligned: float = 0.20
    w_local: float = 0.0           # windowed patch matching: reported but NOT scored until calibrated
    local_radius: int = 3          # window radius in patches (3 -> about 12% of the image side)

    # --- decision thresholds -- PROVISIONAL, previous values do NOT carry over ---
    t_high: float = float(_env("T_HIGH", "0.80"))
    t_low: float = float(_env("T_LOW", "0.65"))
    orient_margin: float = float(_env("ORIENT_MARGIN", "0.03"))

    # --- FAISS / two-stage retrieval ---
    catalog_dir: str = _env("CATALOG_DIR", "./catalog_data")
    faiss_m: int = 32
    ef_construction: int = 200
    ef_search: int = int(_env("EF_SEARCH", "96"))
    retrieval_top_k: int = 100     # stage 1: FAISS candidates
    rerank_top_n: int = 10         # stage 2: deep comparison on the best N
    autosave_every: int = 200      # persist the index every N single adds

    # --- misc ---
    max_upload_bytes: int = 10 * 1024 * 1024
    mismatch_regions: int = 8
    stored_image_max_side: int = 768


settings = Settings()