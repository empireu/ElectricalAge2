# Lead Acid Cells

Sources of the numbers in `BatteryChemistries` (`common/content/battery/BatterySimulation.kt`).

All of them are for one cell and for 1 Ah of the 10 hour capacity:

- Currents are in A/Ah
- Resistances are in ohm * Ah
- Charges are shares of the 10 hour capacity
- Water is in kg/Ah

## Tubular

- [Banner OPzS](https://www.bannerbatterien.com), sheet of the 4 OPzS 200
  - Capacity in 100, 10, 3 and 1 hours, internal resistance, short circuit current, mass, mass of the acid
- [EnerSys PowerSafe OPzS](https://www.enersys.com)
  - Second sheet for the same size, used as a check
- [HOPPECKE manual 7140203152 V1.1](https://www.europe-solarstore.com/download/hoppecke/opzs/Montagehandbuch_geschl_en.pdf)
  - Fig. 7-1: charging curve
  - Fig. 7-6: capacity and temperature
  - Fig. 7-8, 7-9: cycle life, depth of discharge and temperature
  - Tab. 5-2 (DIN EN 50272-2): gassing current

## Block

- [B.B. Battery BP7-12](https://www.ece.unb.ca/Courses/ECE3031/LC/BP7-12_LeadAcidBatterySpecs.pdf)
  - Capacity from 20 hours to 5 minutes, internal resistance
- [RPower OGiV1270LPG](https://rp-group.com/Notlicht/Batterien/OGiV%2012V/Datenblaetter/OGiV1270LPG.pdf)
  - Capacity and temperature
- [Yuasa NP7-12](https://static.rapidonline.com/pdf/13-5793o_v1.pdf)
  - Design life. The 250 full cycles are from the brochure of the NP series

## Guesses

- Resistance while charging of the block type
- Gassing of the block type, which is the one of the tubular type
- Water of the block type
- Loss of capacity when water boils off
- Time constant of the double layer
