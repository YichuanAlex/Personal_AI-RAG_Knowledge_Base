# PaddleOCR-VL Python↔Java Structured Region Contract v2

## job.completed / parse-json response

```json
{
  "docId": "s",
  "pageCount": 3,
  "pages": [
    {
      "page": 1,
      "regions": [
        {
          "regionId": "page_1_r0",
          "label": "text",
          "bbox": [100, 200, 800, 300],
          "score": 0.95,
          "readingOrderIndex": 0,
          "cropPath": "page_1/crops/r0_text.png"
        }
      ],
      "ledger": {
        "detected": 4,
        "recognized": 4,
        "dropped": [],
        "status": "OK"
      }
    }
  ],
  "imageDir": "s",
  "elapsedMs": 1234
}
```

## Field contract

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| regionId | string | yes | page_{N}_r{idx} |
| label | string | yes | text, title, table, figure, formula |
| bbox | [x1,y1,x2,y2] | yes | pixels on original page |
| score | float | yes | detection confidence 0-1 |
| readingOrderIndex | int | yes | 0-based per-page sequence |
| text | string | label=text/title | markdown text |
| html | string | label=table | HTML table |
| latex | string | label=formula | LaTeX |
| cropPath | string | yes | relative path under docOut |

## Ledger

| Field | Description |
|-------|------------|
| detected | regions from layout model |
| recognized | regions with recognition output |
| dropped | [{regionId, label, bbox, reason}] |
| status | OK or SILENT_LOSS |

Assertion: detected == recognized + dropped.length

## Labels (golden↔pipeline confirmed)

{text, title, table, figure, formula} — shared vocabulary.
No translation needed between golden and pipeline.
