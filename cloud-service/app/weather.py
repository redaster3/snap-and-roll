"""OpenWeather API integration with deterministic offline simulation fallback."""

import math
import os
from datetime import datetime, timezone
from typing import Dict

import httpx

OPENWEATHER_API_KEY = os.getenv("OPENWEATHER_API_KEY", "").strip()


def _physics_for_condition(condition: str, temp_c: float, wind_ms: float, description: str, source: str) -> Dict:
    cond = condition.upper()
    if cond == "RAIN":
        return {
            "condition": "RAIN",
            "description": description,
            "temperature_c": round(temp_c, 1),
            "wind_speed_ms": round(wind_ms, 1),
            "friction": 0.992,  # Slippery wet maze
            "wind_ax": 0.0,
            "wind_ay": 0.0,
            "spotlight_radius": -1.0,
            "source": source,
        }
    if cond == "SNOW":
        return {
            "condition": "SNOW",
            "description": description,
            "temperature_c": round(temp_c, 1),
            "wind_speed_ms": round(wind_ms, 1),
            "friction": 0.996,  # Icy low-friction drift
            "wind_ax": 0.04,
            "wind_ay": -0.02,
            "spotlight_radius": -1.0,
            "source": source,
        }
    if cond == "WIND":
        return {
            "condition": "WIND",
            "description": description,
            "temperature_c": round(temp_c, 1),
            "wind_speed_ms": round(wind_ms, 1),
            "friction": 0.975,
            "wind_ax": min(0.28, max(0.08, wind_ms * 0.02)),
            "wind_ay": 0.05,
            "spotlight_radius": -1.0,
            "source": source,
        }
    if cond == "NIGHT":
        return {
            "condition": "NIGHT",
            "description": description,
            "temperature_c": round(temp_c, 1),
            "wind_speed_ms": round(wind_ms, 1),
            "friction": 0.975,
            "wind_ax": 0.0,
            "wind_ay": 0.0,
            "spotlight_radius": 0.42,  # Flashlight radius in normalized DRF
            "source": source,
        }
    return {
        "condition": "CLEAR",
        "description": description,
        "temperature_c": round(temp_c, 1),
        "wind_speed_ms": round(wind_ms, 1),
        "friction": 0.972,
        "wind_ax": 0.0,
        "wind_ay": 0.0,
        "spotlight_radius": -1.0,
        "source": source,
    }


def _simulate_weather(lat: float, lon: float) -> Dict:
    hour_utc = datetime.now(timezone.utc).hour
    bucket = int(abs(math.floor(lat * 10) + math.floor(lon * 10))) % 4
    if hour_utc >= 21 or hour_utc < 5:
        return _physics_for_condition("NIGHT", 12.0, 2.2, "Clear night (flashlight mode)", "simulated")
    if bucket == 1:
        return _physics_for_condition("RAIN", 14.5, 4.1, "Light rain (slippery board)", "simulated")
    if bucket == 2:
        return _physics_for_condition("WIND", 18.0, 9.4, "Gusty wind (cross-breeze push)", "simulated")
    if bucket == 3 and abs(lat) > 45:
        return _physics_for_condition("SNOW", -1.5, 3.0, "Snow flurries (icy surface)", "simulated")
    return _physics_for_condition("CLEAR", 21.0, 2.5, "Clear skies (standard physics)", "simulated")


async def fetch_weather_modifiers(lat: float, lon: float) -> Dict:
    if not OPENWEATHER_API_KEY:
        return _simulate_weather(lat, lon)

    url = "https://api.openweathermap.org/data/2.5/weather"
    params = {"lat": lat, "lon": lon, "appid": OPENWEATHER_API_KEY, "units": "metric"}
    try:
        async with httpx.AsyncClient(timeout=4.0) as client:
            resp = await client.get(url, params=params)
            resp.raise_for_status()
            data = resp.json()

        weather_main = (data.get("weather") or [{}])[0].get("main", "Clear").upper()
        desc = (data.get("weather") or [{}])[0].get("description", "Clear sky").capitalize()
        temp_c = float(data.get("main", {}).get("temp", 20.0))
        wind_ms = float(data.get("wind", {}).get("speed", 1.0))

        # Check local night window using sunrise/sunset
        now_ts = datetime.now(timezone.utc).timestamp()
        sunrise = float(data.get("sys", {}).get("sunrise", 0))
        sunset = float(data.get("sys", {}).get("sunset", 0))
        is_night = sunrise > 0 and sunset > 0 and (now_ts < sunrise or now_ts > sunset)

        if weather_main in ("RAIN", "DRIZZLE", "THUNDERSTORM"):
            cond = "RAIN"
        elif weather_main == "SNOW":
            cond = "SNOW"
        elif wind_ms >= 7.5:
            cond = "WIND"
        elif is_night:
            cond = "NIGHT"
        else:
            cond = "CLEAR"

        return _physics_for_condition(cond, temp_c, wind_ms, desc, "openweather")
    except Exception:
        return _simulate_weather(lat, lon)
