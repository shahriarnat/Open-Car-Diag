package com.opencardiag.ui.car

import com.opencardiag.R
import com.opencardiag.ui.car.CarCatalog.BY_SA_3
import com.opencardiag.ui.car.CarCatalog.BY_SA_3_DE
import com.opencardiag.ui.car.CarCatalog.BY_SA_4
import com.opencardiag.ui.car.CarCatalog.credit

/**
 * Iranian cars and the engine ECUs each is fitted with, from the vehicle lists of
 * [com.opencardiag.core.obd.vehicle.IranianEcuCatalog]. Few of those profiles are verified on a real car, so the picker
 * labels them and keeps automatic detection as the first choice.
 */
internal object IranianCars {
    private const val BY_4 = "CC BY 4.0"

    // Every profile that lists the Peugeot 405 or Pars.
    private val peugeot405Ecus =
        listOf("bosch_me744", "bosch_me749", "siemens_c1x_ef7", "sagem_s2000", "sagem_sl96", "valeo_j3x")

    val brands: List<CarBrand> =
        listOf(
            CarBrand(
                "ikco",
                R.string.brand_ikco,
                R.drawable.brand_ikco,
                Market.IRAN,
                listOf(
                    CarModel(
                        "samand",
                        R.string.model_ikco_samand,
                        R.drawable.car_ikco_samand,
                        credit("Meysam", BY_SA_3, "Samand_LX_311.jpg"),
                        listOf(
                            "siemens_cr3",
                            "bosch_me744",
                            "bosch_me749",
                            "siemens_c1x_ef7",
                            "sagem_s2000",
                            "sagem_sl96",
                            "bosch_me17",
                        ),
                    ),
                    CarModel(
                        "soren",
                        R.string.model_ikco_soren,
                        R.drawable.car_ikco_soren,
                        credit("Diako1971", BY_SA_4, "Soren_ELX.jpg"),
                        listOf("siemens_cr3", "bosch_me749", "ezu"),
                    ),
                    CarModel(
                        "dena",
                        R.string.model_ikco_dena,
                        R.drawable.car_ikco_dena,
                        credit("Jeeputer", BY_SA_4, "IKCO_Dena_Plus_2019_(1398)_Tehran_front_(cropped).jpg"),
                        listOf("bosch_me749_dena", "bosch_me17", "ezu"),
                    ),
                    CarModel(
                        "runna",
                        R.string.model_ikco_runna,
                        R.drawable.car_ikco_runna,
                        credit("FarzamRamazi", BY_SA_4, "Runna2.jpg"),
                        listOf("siemens_cr3"),
                    ),
                    CarModel(
                        "tara",
                        R.string.model_ikco_tara,
                        R.drawable.car_ikco_tara,
                        credit("قندون", BY_4, "IKCO_Tara_01_2025-04-11.jpg"),
                        listOf("ezu"),
                    ),
                    CarModel(
                        "peugeot_405",
                        R.string.model_ikco_peugeot_405,
                        R.drawable.car_ikco_peugeot_405,
                        credit("Nrike darklighter", BY_SA_4, "Peugeot_405_SRI_1992_(cropped).jpg"),
                        peugeot405Ecus,
                    ),
                    CarModel(
                        "pars",
                        R.string.model_ikco_pars,
                        R.drawable.car_ikco_pars,
                        credit("قندون", BY_4, "Peugeot_Pars_01_2024-05-07.jpg"),
                        peugeot405Ecus - "valeo_j3x",
                    ),
                    CarModel(
                        "peugeot_206",
                        R.string.model_ikco_peugeot_206,
                        R.drawable.car_ikco_peugeot_206,
                        credit("Vauxford", BY_SA_4, "2002_Peugeot_206_LX_1.4_Front.jpg"),
                        listOf("bosch_me744", "bosch_me749", "sagem_s2000", "valeo_j3x"),
                    ),
                    CarModel(
                        "peugeot_207",
                        R.string.model_ikco_peugeot_207,
                        R.drawable.car_ikco_peugeot_207,
                        credit(
                            "M 93",
                            BY_SA_3_DE,
                            "Peugeot_207_75_Forever_(Facelift)_–_Frontansicht,_5._Mai_2012,_Ratingen_(cropped).jpg",
                        ),
                        listOf("bosch_me17", "valeo_j3x"),
                    ),
                ),
                logoCredit = credit("292Jacob", BY_SA_4, "Iran_Khodro_symbol.svg"),
            ),
            CarBrand(
                "saipa",
                R.string.brand_saipa,
                R.drawable.brand_saipa,
                Market.IRAN,
                listOf(
                    CarModel(
                        "pride",
                        R.string.model_saipa_pride,
                        R.drawable.car_saipa_pride,
                        credit("Stahlkocher", BY_SA_3, "Kia_Pride_silver_vl.jpg"),
                        listOf("bosch_m797", "siemens_c1x", "siemens_cr3"),
                    ),
                    CarModel(
                        "tiba",
                        R.string.model_saipa_tiba,
                        R.drawable.car_saipa_tiba,
                        credit("Telluride749", BY_SA_4, "Saipa_Tiba.jpg"),
                        listOf("bosch_m797", "siemens_c1x", "siemens_cr3"),
                    ),
                    CarModel(
                        "saina",
                        R.string.model_saipa_saina,
                        R.drawable.car_saipa_saina,
                        credit("SNN", "Attribution", "Saipa_Saina.jpg"),
                        listOf("siemens_cr3"),
                    ),
                ),
            ),
        )
}
