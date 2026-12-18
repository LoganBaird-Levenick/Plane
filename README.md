# Plane

An Android agent you can steer while it works. Ask by voice or text, watch each step, interrupt with a correction, or ask Plane to point out a control and let you take over.

**[Read the engineering specification](docs/engineering-spec.md)** · [Review the decision schema](docs/decision.v1.schema.json)

> “Show me tomorrow’s schedule and draft a text with my first free hour after two. Actually, make that after three.”

Plane should open the schedule while you’re still speaking, recalculate the time as you correct it and leave the draft ready for review. The phone decides which actions are permitted. A paired computer runs MiniCPM-o 4.5 for full-duplex voice and screen understanding.

## Project status

Design proposal, December 2026. This repository contains the specification and its interface contract. There is no installable build or measured performance result yet.

The first phone build targets Android 14 and later using supported app integrations. A separate test build exercises autonomous taps, typing and scrolling across apps on a dedicated Android device. Broader control in a consumer app depends on platform authorization.
