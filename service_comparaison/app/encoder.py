"""Single DINOv2-small backbone on CPU. Global embedding for FAISS, patch tokens for re-ranking."""
import numpy as np
import torch
import torch.nn.functional as F
from PIL import Image
from transformers import AutoModel

from .config import Settings
from .preprocessing import PATCH, letterbox


class Encoder:
    def __init__(self, s: Settings):
        self.s = s
        torch.set_num_threads(s.cpu_threads)
        self.model = AutoModel.from_pretrained(s.dino_model).eval()
        self.embed_dim = int(self.model.config.hidden_size)
        self.grid = s.dino_size // PATCH
        self.mean = torch.tensor([0.485, 0.456, 0.406]).view(3, 1, 1)
        self.std = torch.tensor([0.229, 0.224, 0.225]).view(3, 1, 1)

    def _prepare(self, img: Image.Image):
        canvas, mask = letterbox(img, self.s.dino_size, self.s.pad_color)
        t = torch.from_numpy(np.asarray(canvas, dtype=np.float32) / 255.0).permute(2, 0, 1)
        return (t - self.mean) / self.std, torch.from_numpy(mask)

    @torch.inference_mode()
    def forward(self, imgs: list[Image.Image]):
        """Returns (cls [B,D], patches [B,N,D], mask [B,N] bool). Keep B small (patch tensors are large)."""
        prepared = [self._prepare(i) for i in imgs]
        x = torch.stack([p[0] for p in prepared])
        masks = torch.stack([p[1] for p in prepared])
        hidden = self.model(pixel_values=x).last_hidden_state
        return F.normalize(hidden[:, 0], dim=-1), F.normalize(hidden[:, 1:], dim=-1), masks

    def embed_batch(self, imgs: list[Image.Image]) -> np.ndarray:
        """Global embeddings only (patch tokens are discarded per chunk to keep RAM flat)."""
        out = []
        for i in range(0, len(imgs), self.s.batch_size):
            cls, _, _ = self.forward(imgs[i:i + self.s.batch_size])
            out.append(cls.numpy())
        return np.ascontiguousarray(np.concatenate(out), dtype="float32")

    def embed(self, img: Image.Image) -> np.ndarray:
        return self.embed_batch([img])[0]