"""Local Granite worker. Only the component directory and framed stdio are used."""

import hashlib
import json
import struct
import sys

import numpy as np
import onnxruntime as ort
from tokenizers import Tokenizer


def main():
    ort.disable_telemetry_events()
    # ibm-granite/granite-embedding-311m-multilingual-r2, revision 4439955993.
    for path, expected in {
        "model.onnx": "75f9f258bf5013f5fe8a4dad61dd0fd16ac0cbaa7a106e3d3f41c2d04a42d541",
        "tokenizer.json": "0087c868b33bad550a78a08d19798cfd7f713cde4f020803b8f51f405503e15f",
    }.items():
        with open(path, "rb") as source:
            if hashlib.file_digest(source, "sha256").hexdigest() != expected:
                raise ValueError("Unexpected component data")
    spec = Tokenizer.from_file("tokenizer.json")
    spec.truncation = None
    tokenizer = spec.compile()
    del spec
    options = ort.SessionOptions()
    options.intra_op_num_threads = 4
    options.add_session_config_entry("session.intra_op.allow_spinning", "0")
    session = ort.InferenceSession("model.onnx", options, providers=["CPUExecutionProvider"])
    source, sink = sys.stdin.buffer, sys.stdout.buffer
    while header := source.read(4):
        size, = struct.unpack(">I", header)
        if not 0 < size <= 4194304:
            raise ValueError("Bad frame")
        request = json.loads(source.read(size))
        if request["protocol"] != 1:
            raise ValueError("Bad protocol")
        op = request["op"]
        if op == "hello":
            value = "granite-311m-r2:4439955993:cls384"
        else:
            ids = tokenizer.encode(request["text"]).ids
            if op == "count":
                value = len(ids)
            elif op == "encode" and len(ids) <= 2048:
                tokens = np.asarray([ids], dtype=np.int64)
                inputs = {"input_ids": tokens, "attention_mask": np.ones_like(tokens)}
                output = session.run(None, inputs)[0]
                value = output[0, 0, :384].tolist()
            else:
                raise ValueError("Invalid request")
        body = json.dumps({"protocol": 1, "id": request["id"], "value": value}, allow_nan=False).encode()
        sink.write(struct.pack(">I", len(body)) + body)
        sink.flush()


if __name__ == "__main__":
    main()
