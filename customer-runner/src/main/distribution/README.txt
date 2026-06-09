Splunk Observability SignalFlow Customer Runner
===============================================

This package runs a SignalFlow program against your Splunk Observability Cloud
realm and prints host-level infrastructure metrics in a human-readable report.

Contents
--------
  customer-runner.jar   Runnable application (all dependencies included)
  signalflow.properties Configuration file (realm, API token, SignalFlow program)
  run.sh                Launcher for Linux/macOS
  run.bat               Launcher for Windows
  LICENSE               Third-party and library license terms

Requirements
------------
  - Java 8 or later on the PATH
  - Outbound HTTPS access to https://{realm}.signalfx.com
  - A Splunk Observability access token with API permission

Configuration
-------------
Edit signalflow.properties before running:

  realm         Your Splunk Observability realm (for example: nee)
  X-SF-TOKEN    Your organization access token
  data          The SignalFlow program to execute

Optional query window settings:

  query.start.ms    Start timestamp in milliseconds since epoch
  query.stop.ms     Stop timestamp in milliseconds since epoch
  query.immediate   Set to true to avoid waiting for future data

The application calls:
  https://{realm}.signalfx.com/v2/signalflow/execute

Running
-------
Linux or macOS:

  chmod +x run.sh
  ./run.sh

Windows:

  run.bat

Run with a custom configuration file:

  ./run.sh /path/to/my-signalflow.properties
  run.bat C:\path\to\my-signalflow.properties

Or invoke Java directly:

  java -jar customer-runner.jar signalflow.properties

Output
------
Results are grouped by host name. Published metrics are labeled as:

  Disk Used (%)          from SignalFlow publish label D
  Memory Used (%)        from SignalFlow publish label G
  CPU Utilization (%)    from SignalFlow publish label J

Security
--------
  - Store API tokens outside source control in production environments.
  - Restrict file permissions on signalflow.properties.
  - Rotate tokens if this package is shared broadly.

Support
-------
API reference:
  https://dev.splunk.com/observability/reference/

SignalFlow documentation:
  https://dev.splunk.com/observability/docs/signalflow/
