"""Run in a scratch directory with the upstream ONNX and CLIP BPE vocabulary."""
from pathlib import Path
import gzip
import hashlib
import numpy as np
import onnx
import onnxruntime as ort

model = Path("ms.onnx")
assert hashlib.sha256(model.read_bytes()).hexdigest() == "10921310ddef06557ec1598d1260470a0a4db53f70ffe0deb60b946dcad6d27a"
# English-only prompts. CLIP vocabulary starts with printable ASCII at offset 33.
merges = [tuple(line.split()) for line in gzip.open("vocab.gz", "rt", encoding="utf8").read().splitlines()[1:48895]]
ranks = {pair: i for i, pair in enumerate(merges)}
vocab = {"".join(pair): i + 512 for pair, i in ranks.items()}

def encode(word):
    parts = list(word)
    parts[-1] += "</w>"
    while len(parts) > 1:
        pairs = list(zip(parts, parts[1:]))
        pair = min(pairs, key=lambda p: ranks.get(p, 99999))
        if pair not in ranks:
            break
        i = pairs.index(pair)
        parts[i:i+2] = ["".join(pair)]
    return [vocab.get(p, ord(p[0]) - 33 + 256 * p.endswith("</w>")) for p in parts]

labels = [
    "a river winding through a canyon", "a rocky mesa plateau", "a snowy mountain range",
    "a lake with mountains", "a waterfall", "a sandy ocean beach", "sand dunes in the desert",
    "a volcano", "a forest of trees", "a green fern", "a green leaf", "flowers",
    "a pine cone", "a cactus", "a moss covered rock", "a tree trunk with bark",
    "a rock with sedimentary layers", "a stone or pebble", "a mineral crystal", "an ammonite fossil",
    "a fossil in a rock", "a grass meadow", "a river through a valley", "a rocky cliff",
    "a mushroom", "a person", "food", "a building in a city", "a room indoors", "a car",
    "an animal", "a bird", "an insect", "a computer screen", "text on paper",
    "a household object", "a cartoon drawing", "a blurry photo", "a road", "the cloudy sky",
    "a phone", "a hand", "a toy", "a computer keyboard", "a dog", "a cat"
]
prompts = ["a photo of {}", "a photograph of {}", "a picture of {}"]
session = ort.InferenceSession(str(model), providers=["CPUExecutionProvider"])
vectors = []
for prompt in prompts:
    ids = [[49406] + [t for w in prompt.format(label).split() for t in encode(w)] + [49407] for label in labels]
    length = max(map(len, ids))
    inputs = np.array([row + [0] * (length - len(row)) for row in ids], dtype=np.int64)
    out, = session.run(["text_embeds"], dict(input_ids=inputs, attention_mask=(inputs!=0).astype(np.int64),
                                              pixel_values=np.zeros((1,3,224,224), np.float32)))
    vectors.append(out / np.linalg.norm(out, axis=1, keepdims=True))

weights = np.mean(vectors, axis=0)
weights /= np.linalg.norm(weights, axis=1, keepdims=True)
onnx.utils.extract_model(str(model), "image.onnx", ["pixel_values"], ["image_embeds"], infer_shapes=False)
small = onnx.load("image.onnx")
graph = small.graph
graph.initializer.append(onnx.numpy_helper.from_array(weights.T, "field_labels"))
graph.node.append(onnx.helper.make_node("MatMul", ["image_embeds","field_labels"], ["scores"]))
del graph.output[:]
graph.output.append(onnx.helper.make_tensor_value_info("scores", onnx.TensorProto.FLOAT, [1,len(labels)]))
onnx.checker.check_model(small)
onnx.save(small,"nature.onnx")
check = ort.InferenceSession("nature.onnx", providers=["CPUExecutionProvider"])
from PIL import Image, ImageOps
import sys
for path in sys.argv[1:]:
    image = ImageOps.fit(Image.open(path).convert("RGB"), (224,224))
    pixels = (np.array(image)/255 - [.48145466,.4578275,.40821073]) / [.26862954,.26130258,.27577711]
    scores = check.run(None, {"pixel_values":pixels.transpose(2,0,1)[None].astype(np.float32)})[0][0]
    print(Path(path).name, [(labels[i], round(float(scores[i]),3)) for i in scores.argsort()[:-4:-1]])
