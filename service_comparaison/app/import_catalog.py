"""Bulk catalogue import.

Usage (from the project root):  python -m scripts.import_catalog <folder>

Every image in <folder> becomes one catalogue entry. The part_id is the file name without
extension; text after '__' is ignored, so 'REF123__2.jpg' and 'REF123__3.jpg' are two photos
of part 'REF123'. Re-running on the same folder adds the images again (no de-duplication).
"""
import os
import sys

from PIL import Image, ImageOps
from tqdm import tqdm

from app.catalog import Catalog
from app.config import settings
from app.encoder import Encoder

EXT = (".jpg", ".jpeg", ".png", ".webp")


def main(folder: str) -> None:
    enc = Encoder(settings)
    cat = Catalog(settings.catalog_dir, enc.embed_dim, settings)
    files = sorted(f for f in os.listdir(folder) if f.lower().endswith(EXT))
    bs = settings.batch_size

    for n, i in enumerate(tqdm(range(0, len(files), bs), desc="import")):
        imgs, ids = [], []
        for name in files[i:i + bs]:
            try:
                img = ImageOps.exif_transpose(Image.open(os.path.join(folder, name))).convert("RGB")
            except Exception as e:  # unreadable file: skip, keep going
                print(f"skip {name}: {e}")
                continue
            imgs.append(img)
            ids.append(os.path.splitext(name)[0].split("__")[0])
        if imgs:
            cat.add_batch(ids, enc.embed_batch(imgs), imgs)
        if n % 50 == 49:
            cat.save()
    cat.save()
    print(f"done: {cat.index.ntotal} vectors in catalogue")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit("usage: python -m scripts.import_catalog <folder>")
    main(sys.argv[1])