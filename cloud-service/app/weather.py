"""Live weather API integration (OpenWeatherMap / Open-Meteo) with offline simulation fallback."""

import math
import os
from datetime import datetime, timezone
from typing import Dict, Optional, Tuple

import httpx

_RAIN_CODES = {51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82, 95, 96, 99}
_SNOW_CODES = {71, 73, 75, 77, 85, 86}


def _describe_wmo_code(code: int, is_day: bool) -> Tuple[str, str]:
    if code in (95, 96, 99):
        return "RAIN", "Thunderstorm"
    if code in (51, 53, 55, 56, 57):
        return "RAIN", "Drizzle"
    if code in (61, 63, 65, 66, 67, 80, 81, 82):
        return "RAIN", "Rain"
    if code in _SNOW_CODES:
        return "SNOW", "Snowfall"
    if code in (45, 48):
        return "CLEAR", "Fog"
    if code == 3:
        return "CLEAR", "Overcast"
    if code in (1, 2):
        return "CLEAR", "Partly cloudy" if is_day else "Partly cloudy night"
    return "CLEAR", "Clear sky" if is_day else "Clear night"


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


async def _fetch_open_meteo(lat: float, lon: float) -> Optional[Dict]:
    url = "https://api.open-meteo.com/v1/forecast"
    params = {
        "latitude": lat,
        "longitude": lon,
        "current": "temperature_2m,weather_code,wind_speed_10m,is_day",
        "wind_speed_unit": "ms",
    }
    try:
        async with httpx.AsyncClient(timeout=4.0) as client:
            resp = await client.get(url, params=params)
            resp.raise_for_status()
            current = resp.json().get("current") or {}

        temp_c = float(current.get("temperature_2m", 20.0))
        wind_ms = float(current.get("wind_speed_10m", 1.0))
        wmo_code = int(current.get("weather_code", 0))
        is_day = int(current.get("is_day", 1)) != 0

        cond, desc = _describe_wmo_code(wmo_code, is_day)
        if cond == "CLEAR":
            if wind_ms >= 7.5:
                cond, desc = "WIND", "Gusty winds"
            elif not is_day:
                cond = "NIGHT"
                if wmo_code not in (1, 2, 3, 45, 48):
                    desc = "Clear night"

        return _physics_for_condition(cond, temp_c, wind_ms, desc, "open-meteo")
    except Exception:
        return None


async def fetch_weather_modifiers(lat: float, lon: float) -> Dict:
    api_key = os.getenv("OPENWEATHER_API_KEY", "").strip()
    if api_key:
        url = "https://api.openweathermap.org/data/2.5/weather"
        params = {"lat": lat, "lon": lon, "appid": api_key, "units": "metric"}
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
            pass

    live_open_meteo = await _fetch_open_meteo(lat, lon)
    if live_open_meteo is not None:
        return live_open_meteo

    return _simulate_weather(lat, lon)
