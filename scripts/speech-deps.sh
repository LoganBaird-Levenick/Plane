#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
root=https://github.com/k2-fsa/sherpa-onnx/releases/download
model=sherpa-onnx-streaming-zipformer-en-20M-2023-02-17
out=app/speech
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
curl --retry 3 -fsSL "$root/v1.12.29/sherpa-onnx-1.12.29.aar" -o "$tmp/sherpa.aar"
curl --retry 3 -fsSL "$root/asr-models/$model.tar.bz2" -o "$tmp/asr.tar.bz2"
(cd "$tmp" && sha256sum -c - <<'CHECKSUMS'
2beeb891a6f07043a7993d9957fdd4d6a67ec9b8ccdb573cb9fe57c4834f3376  sherpa.aar
9c559283e8498d3fe95913c79ca1cb454bb26281ac2b102b41306c7d752765d9  asr.tar.bz2
CHECKSUMS
)
mkdir -p "$out/assets/english"
tar -xjf "$tmp/asr.tar.bz2" -C "$tmp" "$model/tokens.txt" "$model/encoder-epoch-99-avg-1.int8.onnx" "$model/decoder-epoch-99-avg-1.onnx" "$model/joiner-epoch-99-avg-1.int8.onnx"
cp "$tmp/sherpa.aar" "$out/sherpa.aar"
cp "$tmp/$model/"* "$out/assets/english/"
