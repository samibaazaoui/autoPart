import asyncio
import io
import time
from contextlib import asynccontextmanager

from fastapi import FastAPI, File, Form, HTTPException, UploadFile
from fastapi.concurrency import run_in_threadpool
from PIL import Image, ImageOps, UnidentifiedImageError

from .catalog import Catalog
from .config import settings
from .encoder import Encoder
from .retrieval import Retrieval
from .scoring import compare

state: dict = {}


@asynccontextmanager
async def lifespan(app: FastAPI):
    enc = Encoder(settings)
    enc.embed(Image.new("RGB", (224, 224)))                       # warm-up
    cat = Catalog(settings.catalog_dir, enc.embed_dim, settings)
    state.update(encoder=enc, catalog=cat, retrieval=Retrieval(enc, cat, settings),
                 sem=asyncio.Semaphore(settings.max_concurrent))
    yield
    cat.save()
    state.clear()


app = FastAPI(title="Part Similarity Service", version="2.0.0", lifespan=lifespan)


async def read_image(f: UploadFile) -> Image.Image:
    data = await f.read(settings.max_upload_bytes + 1)
    if len(data) > settings.max_upload_bytes:
        raise HTTPException(413, f"{f.filename}: file too large")
    try:
        img = Image.open(io.BytesIO(data))
        img.load()
    except (UnidentifiedImageError, OSError):
        raise HTTPException(400, f"{f.filename}: not a valid image")
    return ImageOps.exif_transpose(img).convert("RGB")


@app.get("/health")
def health():
    return {"status": "ok", "model": settings.dino_model, "input_size": settings.dino_size,
            "catalog_size": state["catalog"].index.ntotal}


@app.post("/v1/compare")
async def compare_endpoint(image1: UploadFile = File(...), image2: UploadFile = File(...),
                           check_orientation: bool = Form(True)):
    t0 = time.perf_counter()
    a, b = await read_image(image1), await read_image(image2)
    async with state["sem"]:
        result = await run_in_threadpool(compare, state["encoder"], a, b, settings, check_orientation)
    result["latency_ms"] = round((time.perf_counter() - t0) * 1000, 1)
    return result


@app.post("/v1/search")
async def search_endpoint(image: UploadFile = File(...), limit: int = Form(5),
                          top_k: int = Form(100), rerank_n: int = Form(10)):
    t0 = time.perf_counter()
    img = await read_image(image)
    async with state["sem"]:
        result = await run_in_threadpool(
            state["retrieval"].search, img,
            max(1, min(limit, 50)), max(1, min(top_k, 1000)), max(1, min(rerank_n, 50)))
    result["latency_ms"] = round((time.perf_counter() - t0) * 1000, 1)
    return result


@app.post("/v1/catalog/add")
async def catalog_add(part_id: str = Form(...), image: UploadFile = File(...)):
    img = await read_image(image)
    async with state["sem"]:
        vec = await run_in_threadpool(state["encoder"].embed, img)
    cat: Catalog = state["catalog"]
    total = await run_in_threadpool(cat.add_batch, [part_id], vec.reshape(1, -1), [img])
    await run_in_threadpool(cat.maybe_save, settings.autosave_every)
    return {"part_id": part_id, "catalog_size": total}
