"""Small reproducible photo smoke set; not an independent accuracy benchmark."""
from pathlib import Path
import time
import numpy as np
import onnxruntime as ort
from PIL import Image, ImageOps

data = Path("core/data/src/main")
model = ort.InferenceSession(str(data / "assets/vision/nature.onnx"), providers=["CPUExecutionProvider"])
photography = Path("specs/002-modern-naturalism/photography")
app = Path("app/src/main/res/drawable-nodpi")
photos = [(photography/"field_bend.jpg", {0,22}), (photography/"field_lake.jpg", {3}),
          (photography/"field_pines.jpg", {3,8}), (photography/"field_mesa.jpg", {1,23}),
          (app/"field_sandstone.jpg", {16,23}), (app/"field_strata.jpg", {16,23}),
          (app/"field_dawn.jpg", set())]
for path, expected in photos:
    with Image.open(path) as src:
        crop = ImageOps.fit(src.convert("RGB"), (224,224))
    pixels = (np.array(crop)/255 - [.48145466,.4578275,.40821073]) / [.26862954,.26130258,.27577711]
    t = time.perf_counter()
    scores = model.run(None, {"pixel_values":pixels.transpose(2,0,1)[None].astype(np.float32)})[0][0]
    ms = (time.perf_counter() - t)*1000
    first, second = scores.argsort()[:-3:-1]
    result = first if first < 24 and scores[first] >= .35 and scores[first]-scores[second] >= .006 else None
    status = ("inspect" if not expected else "abstain" if result is None else "match" if result in expected else "mismatch")
    print(path.name, status, result, round(float(scores[first]), 3), round(ms,1), "ms")
