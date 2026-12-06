// ===== Shared by the Trajets and Missions pages: understand a day of GPS points =====
// - "Arrêts": the agent stayed in the same place (60 m) for at least 5 minutes.
// - Points while moving: small dots (time + speed on hover).
// - A legend on the map explains each symbol.
const SmartGeoJourney = (() => {
    const STOP_RADIUS_M = 60;
    const STOP_MIN_MINUTES = 5;
    const DOT_SPACING_M = 250;

    const time = iso => new Date(iso).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
    const kmh = speed => Math.round((speed || 0) * 3.6);

    function duration(minutes) {
        if (minutes < 60) return `${minutes} min`;
        return `${Math.floor(minutes / 60)} h ${String(minutes % 60).padStart(2, '0')}`;
    }

    /** Distance in meters (haversine), without needing a map. */
    function meters(lat1, lng1, lat2, lng2) {
        const r = 6371000;
        const toRad = d => d * Math.PI / 180;
        const dLat = toRad(lat2 - lat1);
        const dLng = toRad(lng2 - lng1);
        const a = Math.sin(dLat / 2) ** 2 + Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLng / 2) ** 2;
        return 2 * r * Math.asin(Math.sqrt(a));
    }

    /** Points must be sorted by time. Returns [{ lat, lng, from, to, minutes, first, last }]. */
    function findStops(points) {
        const stops = [];
        let i = 0;
        while (i < points.length) {
            let lat = points[i].latitude;
            let lng = points[i].longitude;
            let j = i;
            // grow the group while the next point stays near its center
            while (j + 1 < points.length && meters(lat, lng, points[j + 1].latitude, points[j + 1].longitude) <= STOP_RADIUS_M) {
                j++;
                const n = j - i + 1;
                lat += (points[j].latitude - lat) / n;
                lng += (points[j].longitude - lng) / n;
            }
            const minutes = Math.round((new Date(points[j].recordedAt) - new Date(points[i].recordedAt)) / 60000);
            if (j > i && minutes >= STOP_MIN_MINUTES) {
                stops.push({ lat, lng, from: points[i].recordedAt, to: points[j].recordedAt, minutes, first: i, last: j });
                i = j + 1;
            } else {
                i++;
            }
        }
        return stops;
    }

    /**
     * Draws the moving points (small dots) and the given stops (pills "⏸ 28 min").
     * stopsToDraw: [{ stop, unplanned }] — stops at a mission can be left out (the mission pin is enough).
     */
    function drawPoints(layer, points, allStops, stopsToDraw) {
        const inStop = new Set();
        allStops.forEach(s => { for (let k = s.first; k <= s.last; k++) inStop.add(k); });

        // Moving points: at most one dot every ~250 m (a phone sends one every 30 s: too many to draw)
        let lastDot = null;
        points.forEach((p, i) => {
            if (i === 0 || i === points.length - 1 || inStop.has(i)) return;
            if (lastDot && meters(lastDot.latitude, lastDot.longitude, p.latitude, p.longitude) < DOT_SPACING_M) return;
            lastDot = p;
            L.circleMarker([p.latitude, p.longitude], {
                radius: 3.5, color: '#ffffff', weight: 1.5, fillColor: '#2F49B0', fillOpacity: 1
            }).bindTooltip(`En déplacement · ${time(p.recordedAt)} · ${kmh(p.speed)} km/h`).addTo(layer);
        });

        stopsToDraw.forEach(({ stop, unplanned }) => {
            const label = unplanned ? `Arrêt non prévu · ${duration(stop.minutes)}` : duration(stop.minutes);
            L.marker([stop.lat, stop.lng], {
                zIndexOffset: 400,
                icon: L.divIcon({
                    className: '',
                    html: `<div class="jr-stop ${unplanned ? 'unplanned' : ''}"><i class="bi bi-pause-fill"></i>${label}</div>`,
                    iconSize: null,
                    iconAnchor: [-12, 12]   // the pill sits just to the RIGHT of the place (doesn't hide pins)
                })
            }).bindTooltip(`${unplanned ? 'Arrêt non prévu' : 'Arrêt'} de ${duration(stop.minutes)} · ${time(stop.from)} → ${time(stop.to)}`)
                .addTo(layer);
        });
    }

    /** Legend in the bottom-left corner of a Leaflet map. items: subset of the keys below. */
    function addLegend(map, items, position = 'bottomleft') {
        const all = {
            start: '<span class="jr-key"><i class="jr-dot start"></i>Départ</span>',
            end: '<span class="jr-key"><i class="jr-dot end"></i>Arrivée / position actuelle</span>',
            move: '<span class="jr-key"><i class="jr-dot move"></i>En déplacement</span>',
            stop: '<span class="jr-key"><span class="jr-stop mini"><i class="bi bi-pause-fill"></i></span>Arrêt (5 min ou plus)</span>',
            unplanned: '<span class="jr-key"><span class="jr-stop mini unplanned"><i class="bi bi-pause-fill"></i></span>Arrêt non prévu</span>'
        };
        const legend = L.control({ position });
        legend.onAdd = () => {
            const div = L.DomUtil.create('div', 'jr-legend');
            div.innerHTML = items.map(k => all[k]).join('');
            return div;
        };
        legend.addTo(map);
        return legend;
    }

    /**
     * Waypoints for OSRM: points closer than 60 m to the previous one are merged
     * (otherwise OSRM circles around the block to pass through each of them), max 100 points.
     */
    function routeWaypoints(latlngs) {
        const kept = [];
        latlngs.forEach((p, i) => {
            const prev = kept.at(-1);
            const isLast = i === latlngs.length - 1;
            if (!prev || meters(prev[0], prev[1], p[0], p[1]) >= STOP_RADIUS_M) kept.push(p);
            else if (isLast) kept[kept.length - 1] = p;
        });
        const step = Math.ceil(kept.length / 100);
        return kept.filter((p, i) => i % step === 0 || i === kept.length - 1);
    }

    /** OSRM url for a road path through these points (U-turns allowed at each point). */
    function osrmUrl(latlngs) {
        const coords = routeWaypoints(latlngs).map(([lat, lng]) => `${lng},${lat}`).join(';');
        return `https://router.project-osrm.org/route/v1/driving/${coords}?overview=full&geometries=geojson&continue_straight=false`;
    }

    return { findStops, drawPoints, addLegend, duration, meters, time, routeWaypoints, osrmUrl };
})();
