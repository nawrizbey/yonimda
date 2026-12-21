import httpx
import pytest

from app.routers import route as route_mod

OSRM_OK = {
    "code": "Ok",
    "routes": [
        {
            "distance": 352.4,
            "duration": 290.0,
            "geometry": {"type": "LineString", "coordinates": [[60.6310, 41.5500], [60.6312, 41.5507], [60.6330, 41.5512]]},
            "legs": [
                {
                    "steps": [
                        {"distance": 80.2, "duration": 60, "name": "Xonqa koʻchasi",
                         "maneuver": {"type": "depart", "modifier": "straight"}},
                        {"distance": 120.0, "duration": 100, "name": "",
                         "maneuver": {"type": "turn", "modifier": "left", "location": [60.62, 41.55]}},
                        {"distance": 152.2, "duration": 130, "name": "Al-Xorazmiy",
                         "maneuver": {"type": "new name", "modifier": "right"}},
                        {"distance": 0, "duration": 0, "name": "",
                         "maneuver": {"type": "arrive"}},
                    ]
                }
            ],
        }
    ],
}


@pytest.fixture
def osrm(monkeypatch):
    calls: list[httpx.Request] = []
    state = {"handler": lambda req: httpx.Response(200, json=OSRM_OK)}

    def handler(request: httpx.Request) -> httpx.Response:
        calls.append(request)
        return state["handler"](request)

    monkeypatch.setattr(route_mod, "osrm_client", lambda: httpx.AsyncClient(transport=httpx.MockTransport(handler)))
    return calls, state


PARAMS = {"from_lat": 41.55, "from_lng": 60.631, "to_lat": 41.5512, "to_lng": 60.633}


async def test_route_foot(client, osrm):
    calls, _ = osrm
    r = await client.get("/route", params=PARAMS)
    assert r.status_code == 200, r.text
    body = r.json()
    assert body["mode"] == "foot"
    assert body["distance_m"] == 352
    assert body["distance_text"] == "350 m"
    assert body["duration_s"] == 290
    assert body["duration_text"] == "5 daqiqa"
    assert body["duration_short"] == "5 daq"
    assert body["summary_text"] == "350 m · piyoda"
    assert body["geometry"][0] == [41.55, 60.631]
    assert body["geometry"][-1] == [41.5512, 60.633]
    steps = body["steps"]
    assert [s["instruction"] for s in steps] == [
        "Yoʻlga chiqing", "Chapga buriling", "Oʻngga buriling", "Manzilga yetib keldingiz",
    ]
    assert steps[1]["distance_m"] == 120
    assert steps[1]["distance_text"] == "120 m"
    assert steps[1]["maneuver"] == "turn"
    assert steps[1]["location"] == [41.55, 60.62]
    assert steps[1]["modifier"] == "left"
    assert steps[0]["street"] == "Xonqa koʻchasi"
    assert steps[1]["street"] is None
    assert steps[-1]["distance_text"] is None

    [req] = calls
    assert req.url.path == "/route/v1/foot/60.631000,41.550000;60.633000,41.551200"
    assert req.url.host == "osrm-foot"
    assert req.url.params["overview"] == "full"
    assert req.url.params["geometries"] == "geojson"
    assert req.url.params["steps"] == "true"


async def test_route_car_ru(client, osrm):
    calls, _ = osrm
    r = await client.get("/route", params={**PARAMS, "mode": "car", "lang": "ru"})
    assert r.status_code == 200
    body = r.json()
    assert body["mode"] == "car"
    assert body["duration_text"] == "5 мин"
    assert body["steps"][1]["instruction"] == "Поверните налево"
    assert calls[0].url.host == "osrm-car"
    assert calls[0].url.path.startswith("/route/v1/driving/")


async def test_route_unavailable(client, osrm):
    _, state = osrm

    def boom(request):
        raise httpx.ConnectError("down", request=request)

    state["handler"] = boom
    r = await client.get("/route", params=PARAMS)
    assert r.status_code == 503
    assert r.json()["detail"] == "route_unavailable"

    state["handler"] = lambda req: httpx.Response(502, text="<html>bad gateway</html>")
    r = await client.get("/route", params=PARAMS)
    assert r.status_code == 503
    assert r.json()["detail"] == "route_unavailable"


async def test_route_no_route(client, osrm):
    _, state = osrm
    state["handler"] = lambda req: httpx.Response(400, json={"code": "NoRoute", "message": "Impossible route"})
    r = await client.get("/route", params=PARAMS)
    assert r.status_code == 404
    assert r.json()["detail"] == "no_route"


async def test_route_validation(client, osrm):
    r = await client.get("/route", params={**PARAMS, "mode": "bus"})
    assert r.status_code == 422
    r = await client.get("/route", params={"from_lat": 41.55})
    assert r.status_code == 422


async def test_route_modes(client):
    r = await client.get("/route/modes")
    assert r.status_code == 200
    modes = r.json()
    assert [m["mode"] for m in modes] == ["foot", "car", "bus", "taxi"]
    assert modes[0]["available"] is True and modes[0]["name"] == "Piyoda"
    assert modes[2] == {"mode": "bus", "name": "Avtobus", "available": False, "label": "Tez orada"}
    r = await client.get("/route/modes", params={"lang": "en"})
    assert r.json()[3]["label"] == "Coming soon"


def test_format_duration():
    f = route_mod.format_duration
    assert f(290) == "5 daqiqa"
    assert f(10) == "1 daqiqa"
    assert f(4200) == "1 soat 10 daqiqa"
    assert f(3600) == "1 soat"
    assert f(4200, "en") == "1 h 10 min"
    assert f(4200, "uz", short=True) == "1 soat 10 daq"


def test_step_instructions():
    s = route_mod.step_instruction
    assert s("continue", "straight", "uz") == "Toʻgʻriga yuring"
    assert s("new name", None, "uz") == "Toʻgʻriga yuring"
    assert s("turn", "slight right", "uz") == "Biroz oʻngga buriling"
    assert s("turn", "uturn", "uz") == "Orqaga qayriling"
    assert s("roundabout", "right", "uz", 2) == "Aylanmadan 2-chiqishga chiqing"
    assert s("roundabout", None, "uz") == "Aylanma yoʻlga kiring"
    assert s("fork", "slight left", "en") == "Keep left at the fork"
    assert s("end of road", "right", "ru") == "Поверните направо"
    assert s("weird", "weird", "uz") == "Toʻgʻriga yuring"
