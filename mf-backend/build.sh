#!/bin/sh
# Joins the parts into one file to paste into Google Apps Script
cd "$(dirname "$0")" && mkdir -p dist && cat Core.js Zip.js Data.js Code.js Algo.js > dist/Code.gs && echo "dist/Code.gs ready"
