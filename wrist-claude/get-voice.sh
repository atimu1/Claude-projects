#!/bin/bash
# Fetches the offline "Hey Claude" and speech detectors (sherpa-onnx, Apache-2.0) into the watch app, and checks them.
set -e
cd "$(dirname "$0")"
R=https://github.com/k2-fsa/sherpa-onnx/releases/download
M=sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01
A=watch/src/main/assets/kws
mkdir -p watch/libs $A
curl -fsSL --retry 3 -o watch/libs/sherpa-onnx.aar $R/v1.13.6/sherpa-onnx-1.13.6.aar
curl -fsSL --retry 3 -o $A/silero_vad.onnx $R/asr-models/silero_vad.onnx
T=$(mktemp -d)
curl -fsSL --retry 3 $R/kws-models/$M.tar.bz2 | tar xj -C $T
E=epoch-12-avg-2-chunk-16-left-64
cp $T/$M/encoder-$E.int8.onnx $A/encoder.onnx
cp $T/$M/decoder-$E.onnx $A/decoder.onnx
cp $T/$M/joiner-$E.int8.onnx $A/joiner.onnx
cp $T/$M/tokens.txt $A/
cp keywords.txt $A/
sha256sum -c <<X
0012d9a28f15bd6fb966b62b70a75da3990512fdccce28b83098248ce4be1698  watch/libs/sherpa-onnx.aar
9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6  $A/silero_vad.onnx
1e721676515bcd42a186979733981213c66c80db680e1cc582dfedf3be76e678  $A/encoder.onnx
f61ebd3eed3773a44d088d53dfae92dbb6aec4839f4dcaee2d402414741663a3  $A/decoder.onnx
eae9da0c7e1e6c6a3f4cc42d167899c388f6c6701b94cb96320e4f55df79624c  $A/joiner.onnx
X
