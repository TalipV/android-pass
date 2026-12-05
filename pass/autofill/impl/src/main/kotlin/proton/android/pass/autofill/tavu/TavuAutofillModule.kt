package proton.android.pass.autofill.tavu

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** TAVU: bindings for the fork's own autofill classes. */
@Module
@InstallIn(SingletonComponent::class)
abstract class TavuAutofillModule {

    @Binds
    abstract fun bindTavuQuickCreator(impl: TavuQuickCreatorImpl): TavuQuickCreator
}
